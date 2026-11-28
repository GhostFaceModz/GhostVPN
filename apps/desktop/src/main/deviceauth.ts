import crypto from "node:crypto";

const PKCS8_X25519 = Buffer.from("302e020100300506032b656e04220420", "hex");
const SPKI_X25519 = Buffer.from("302a300506032b656e032100", "hex");

function field(config: string, key: string): string {
  const line = config.split(/\r?\n/).map((item) => item.trim()).find((item) => item.toLowerCase().startsWith(key.toLowerCase()) && item.includes("="));
  return line ? line.slice(line.indexOf("=") + 1).trim() : "";
}

/**
 * Proves to the GhostVPN API which enrolled device is calling, using keys the tunnel
 * already has: X25519(device private key, server public key) is a secret only this PC
 * and the server can compute. Each request carries an HMAC over method, path and time.
 */
export function deviceHeaders(config: string | undefined, method: string, route: string): Record<string, string> {
  if (!config) return {};
  try {
    const priv = Buffer.from(field(config, "PrivateKey"), "base64");
    const server = Buffer.from(field(config, "PublicKey"), "base64");
    if (priv.length !== 32 || server.length !== 32) return {};
    const privateKey = crypto.createPrivateKey({ key: Buffer.concat([PKCS8_X25519, priv]), format: "der", type: "pkcs8" });
    const publicKey = crypto.createPublicKey({ key: Buffer.concat([SPKI_X25519, server]), format: "der", type: "spki" });
    const shared = crypto.diffieHellman({ privateKey, publicKey });
    const mine = (crypto.createPublicKey(privateKey).export({ format: "der", type: "spki" }) as Buffer).subarray(-32);
    const stamp = String(Math.floor(Date.now() / 1000));
    const sig = crypto.createHmac("sha256", shared).update(`${method.toUpperCase()}\n${route.split("?")[0]}\n${stamp}`).digest("hex");
    return { "X-Ghost-Key": mine.toString("base64"), "X-Ghost-Time": stamp, "X-Ghost-Sig": sig };
  } catch {
    return {};
  }
}
