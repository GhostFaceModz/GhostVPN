import { generateKeyPairSync } from "node:crypto";
import fs from "node:fs";
import https from "node:https";
import os from "node:os";
import path from "node:path";
import { InviteError, requestPinned } from "./invite";
import { BAKED, serverReady } from "../shared/baked";

export type Session = {
  address: string;
  dns: string;
  serverPublicKey: string;
  presharedKey: string;
  endpoint: string;
  allowedIps: string;
  persistentKeepalive: number;
  mtu: number;
  clientId: string;
  serverName?: string;
};

type Keys = { privateKey: string; publicKey: string };

export function generateWireGuardKeys(): Keys {
  const { publicKey, privateKey } = generateKeyPairSync("x25519");
  const priv = (privateKey.export({ format: "der", type: "pkcs8" }) as Buffer).subarray(-32);
  const pub = (publicKey.export({ format: "der", type: "spki" }) as Buffer).subarray(-32);
  return { privateKey: priv.toString("base64"), publicKey: pub.toString("base64") };
}

export function loadOrCreateKeys(file: string): Keys {
  try {
    const parsed = JSON.parse(fs.readFileSync(file, "utf8")) as Keys;
    if (parsed.privateKey && parsed.publicKey) return parsed;
  } catch {
    // First launch creates the keypair.
  }
  const keys = generateWireGuardKeys();
  fs.mkdirSync(path.dirname(file), { recursive: true });
  fs.writeFileSync(file, JSON.stringify(keys), { mode: 0o600 });
  return keys;
}

export function buildInterfaceConfig(privateKey: string, session: Session, adBlock: boolean, mtu: number): string {
  const dns = adBlock ? session.dns || "10.8.0.1" : "1.1.1.1";
  const lines = [
    "[Interface]",
    `PrivateKey = ${privateKey}`,
    `Address = ${session.address}`,
    `DNS = ${dns}`,
    `MTU = ${mtu}`,
    "",
    "[Peer]",
    `PublicKey = ${session.serverPublicKey}`,
  ];
  if (session.presharedKey) lines.push(`PresharedKey = ${session.presharedKey}`);
  lines.push(
    `Endpoint = ${session.endpoint}`,
    `AllowedIPs = ${session.allowedIps || "0.0.0.0/0, ::/0"}`,
    `PersistentKeepalive = ${session.persistentKeepalive || 25}`,
    "",
  );
  return lines.join("\n");
}

export async function enrollDevice(deviceName: string, publicKey: string): Promise<Session> {
  if (!serverReady()) {
    throw new InviteError("This build is waiting for the London server. Set the host, group code, and certificate pin, then rebuild.");
  }
  const payload = await requestPinned(
    { host: BAKED.host, port: BAKED.port, code: BAKED.groupCode, pin: BAKED.certPin },
    deviceName,
    { path: "/v1/enroll", json: { code: BAKED.groupCode, deviceName, publicKey } },
  );
  return payload as unknown as Session;
}

export async function timedDownload(urlPath: string): Promise<{ mbps: number; seconds: number }> {
  if (!serverReady()) throw new InviteError("The server address is not in this build yet.");
  const started = Date.now();
  const result = await requestPinned(
    { host: BAKED.host, port: BAKED.port, code: "unused", pin: BAKED.certPin },
    os.hostname(),
    { path: urlPath, method: "GET", raw: true, maxBytes: 9_000_000 },
  );
  const seconds = Math.max(0.05, (Date.now() - started) / 1000);
  const megabits = ((result.bytes || 2_000_000) * 8) / 1_000_000;
  return { mbps: megabits / seconds, seconds };
}

export function publicIp(): Promise<string> {
  return new Promise((resolve, reject) => {
    const req = https.get("https://api.ipify.org", { timeout: 8000 }, (response) => {
      const chunks: Buffer[] = [];
      response.on("data", (chunk: Buffer) => chunks.push(chunk));
      response.on("end", () => resolve(Buffer.concat(chunks).toString("utf8").trim()));
    });
    req.on("error", reject);
    req.on("timeout", () => {
      req.destroy();
      reject(new Error("timeout"));
    });
  });
}
