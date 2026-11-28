import crypto from "node:crypto";
import https from "node:https";
import net from "node:net";
import tls from "node:tls";
import { parseInvite, type InviteLink } from "../shared/wg";

export class InviteError extends Error {
  constructor(message: string) {
    super(message);
    this.name = "InviteError";
  }
}

export function certificatePin(der: Buffer): string {
  return crypto.createHash("sha256").update(der).digest("hex");
}

/**
 * Talk to the GhostVPN invite API. The server uses a private certificate, so
 * the system trust store will not recognise it. rejectUnauthorized is off
 * only because the invite's pin is checked against the leaf certificate.
 * A missing or mismatched pin still fails the connection.
 */
type PinnedOptions = {
  path?: string;
  method?: "GET" | "POST" | "DELETE";
  json?: unknown;
  token?: string;
  headers?: Record<string, string>;
  raw?: boolean;
  maxBytes?: number;
  upload?: Buffer;
};

export function requestPinned(
  invite: InviteLink,
  deviceName = "device",
  options: PinnedOptions = {},
): Promise<{ config: string; serverName: string; bytes?: number; [key: string]: unknown }> {
  const method = options.method ?? "POST";
  const bodyObject = options.json ?? (method === "POST" ? { code: invite.code, deviceName } : undefined);
  const body: string | Buffer = options.upload ?? (bodyObject === undefined ? "" : JSON.stringify(bodyObject));
  const redeem = options.path === undefined && !options.raw;
  return new Promise((resolve, reject) => {
    let settled = false;
    const fail = (error: Error): void => {
      if (settled) return;
      settled = true;
      reject(error);
    };
    const succeed = (value: { config: string; serverName: string; bytes?: number }): void => {
      if (settled) return;
      settled = true;
      resolve(value);
    };
    const req = https.request(
      {
        host: invite.host,
        port: invite.port,
        path: options.path ?? "/v1/redeem",
        method,
        headers: {
          ...(body.length
            ? {
                "Content-Type": options.upload ? "application/octet-stream" : "application/json",
                "Content-Length": Buffer.byteLength(body),
              }
            : {}),
          Accept: options.raw ? "application/octet-stream" : "application/json",
          ...(options.token ? { Authorization: `Bearer ${options.token}` } : {}),
          ...(options.headers ?? {}),
        },
        rejectUnauthorized: false,
        servername: net.isIP(invite.host) ? undefined : invite.host,
        timeout: 20000,
        checkServerIdentity: (_host, cert) => pinCertificate(cert, invite.pin),
      },
      (response) => {
        const peer = (req.socket as tls.TLSSocket).getPeerCertificate?.();
        const pinError = peer?.raw
          ? pinCertificate(peer, invite.pin)
          : new InviteError("The server didn't present a certificate.");
        if (pinError) {
          req.destroy();
          fail(pinError);
          return;
        }
        const chunks: Buffer[] = [];
        response.on("data", (chunk: Buffer) => {
          chunks.push(chunk);
          const max = options.maxBytes ?? (options.raw ? 9_000_000 : 65536);
          if (chunks.reduce((sum, item) => sum + item.length, 0) > max) {
            req.destroy();
            fail(new InviteError("The server sent an unexpectedly large reply."));
          }
        });
        response.on("end", () => {
          if (settled) return;
          const buffer = Buffer.concat(chunks);
          if (options.raw) {
            if ((response.statusCode ?? 500) >= 400) {
              fail(new InviteError("The speed test didn't complete."));
              return;
            }
            succeed({ config: "", serverName: "", bytes: buffer.length });
            return;
          }
          const raw = buffer.toString("utf8");
          let payload: { config?: string; serverName?: string; message?: string };
          try {
            payload = JSON.parse(raw) as typeof payload;
          } catch {
            fail(new InviteError("The server's reply was not one GhostVPN understands."));
            return;
          }
          if ((response.statusCode ?? 500) >= 400) {
            fail(new InviteError(payload.message || "The server refused that request."));
            return;
          }
          if (redeem && !payload.config) {
            fail(new InviteError(payload.message || "That invite didn't work. Ask for a fresh one."));
            return;
          }
          succeed({ config: payload.config || "", serverName: payload.serverName || "GhostVPN", ...payload });
        });
      },
    );
    req.on("timeout", () => {
      req.destroy();
      fail(new InviteError("The server didn't answer. Check the address, and that port 8443 is open."));
    });
    req.on("error", (error) => {
      fail(error instanceof InviteError ? error : new InviteError(error.message || "Couldn't reach the GhostVPN server."));
    });
    if (body.length) req.write(body);
    req.end();
  });
}

function pinCertificate(cert: tls.PeerCertificate, expectedPin: string): Error | undefined {
  if (!cert.raw) return new InviteError("The server didn't present a certificate.");
  const actual = certificatePin(cert.raw);
  if (actual !== expectedPin.toLowerCase()) {
    return new InviteError("This server's certificate doesn't match the invite. Don't continue.");
  }
  return undefined;
}

export function inviteFromText(text: string): InviteLink {
  const invite = parseInvite(text);
  if (!invite) {
    throw new InviteError("That isn't a GhostVPN invite. Paste the whole ghostvpn:// link.");
  }
  return invite;
}
