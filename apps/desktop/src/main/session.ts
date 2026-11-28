import net from "node:net";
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

/** Ping (API round trip), 8 MB download and 3 MB upload against the London server. */
export async function speedTest(): Promise<{ downMbps: number; upMbps: number; pingMs: number }> {
  if (!serverReady()) throw new InviteError("The server address is not in this build yet.");
  const target = { host: BAKED.host, port: BAKED.port, code: "unused", pin: BAKED.certPin };
  await requestPinned(target, os.hostname(), { path: "/v1/health", method: "GET" });
  const pingMs = Math.min(await tcpRtt(), await tcpRtt(), await tcpRtt());
  const downStart = Date.now();
  const down = await requestPinned(target, os.hostname(), { path: "/v1/speedtest?bytes=8000000", method: "GET", raw: true, maxBytes: 9_000_000 });
  const downSeconds = Math.max(0.05, (Date.now() - downStart) / 1000);
  const upload = Buffer.alloc(3_000_000);
  const upStart = Date.now();
  await requestPinned(target, os.hostname(), { path: "/v1/speedtest", method: "POST", upload });
  const upSeconds = Math.max(0.05, (Date.now() - upStart) / 1000);
  return {
    downMbps: ((down.bytes || 0) * 8) / 1_000_000 / downSeconds,
    upMbps: (upload.length * 8) / 1_000_000 / upSeconds,
    pingMs,
  };
}

/** One TCP connect to the API port: a single round trip, without the TLS handshake. */
function tcpRtt(): Promise<number> {
  return new Promise((resolve) => {
    const started = Date.now();
    const socket = net.connect({ host: BAKED.host, port: BAKED.port, timeout: 5000 }, () => {
      resolve(Date.now() - started);
      socket.destroy();
    });
    socket.on("error", () => resolve(9999));
    socket.on("timeout", () => {
      socket.destroy();
      resolve(9999);
    });
  });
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
