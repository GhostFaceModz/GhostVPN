import { execFile, spawn } from "node:child_process";
import crypto from "node:crypto";
import dns from "node:dns";
import fs from "node:fs";
import https from "node:https";
import net from "node:net";
import os from "node:os";
import path from "node:path";

/** One TCP connect round trip, in ms, or null. Used when ICMP ping is blocked. */
export function tcpPing(host: string, port: number, timeoutMs = 3000): Promise<number | null> {
  return new Promise((resolve) => {
    if (!host) return resolve(null);
    const started = process.hrtime.bigint();
    const socket = net.connect({ host, port, timeout: timeoutMs }, () => {
      resolve(Math.max(1, Math.round(Number(process.hrtime.bigint() - started) / 1e6)));
      socket.destroy();
    });
    socket.on("error", () => resolve(null));
    socket.on("timeout", () => {
      socket.destroy();
      resolve(null);
    });
  });
}

function httpsText(url: string, timeoutMs = 8000): Promise<string> {
  return new Promise((resolve, reject) => {
    const req = https.get(url, { timeout: timeoutMs, headers: { "User-Agent": "GhostVPN" } }, (response) => {
      const chunks: Buffer[] = [];
      response.on("data", (chunk: Buffer) => chunks.push(chunk));
      response.on("end", () => {
        if ((response.statusCode ?? 500) >= 400) reject(new Error(`HTTP ${response.statusCode}`));
        else resolve(Buffer.concat(chunks).toString("utf8").trim());
      });
    });
    req.on("error", reject);
    req.on("timeout", () => {
      req.destroy();
      reject(new Error("timeout"));
    });
  });
}

/** Our public IPv4 as the internet sees it, from two independent services. */
export async function publicIpAny(): Promise<string> {
  for (const url of ["https://api.ipify.org", "https://ipv4.icanhazip.com"]) {
    try {
      const ip = await httpsText(url);
      if (/^\d+\.\d+\.\d+\.\d+$/.test(ip)) return ip;
    } catch {
      // try the next one
    }
  }
  return "";
}

export function resolveAd(): Promise<string> {
  return new Promise((resolve) => dns.lookup("doubleclick.net", { family: 4 }, (error, address) => resolve(error ? "" : address)));
}

/** Resolves domain excludes to IPv4 /32s; IPs and CIDRs pass through. */
export async function resolveExcludes(items: string[]): Promise<string[]> {
  const out: string[] = [];
  for (const item of items) {
    const value = item.trim();
    if (!value) continue;
    if (/^\d+\.\d+\.\d+\.\d+(\/\d+)?$/.test(value)) {
      out.push(value);
      continue;
    }
    const addresses = await dns.promises.resolve4(value).catch(() => [] as string[]);
    out.push(...addresses.map((address) => `${address}/32`));
  }
  return out;
}

// ----- App lock (PIN) -----

export function hashPin(pin: string, salt = crypto.randomBytes(16).toString("hex")): { salt: string; hash: string } {
  return { salt, hash: crypto.scryptSync(pin, salt, 32).toString("hex") };
}

export function checkPin(pin: string, salt: string, hash: string): boolean {
  if (!salt || !hash) return false;
  const test = Buffer.from(hashPin(pin, salt).hash, "hex");
  const want = Buffer.from(hash, "hex");
  return test.length === want.length && crypto.timingSafeEqual(test, want);
}

const HELLO_PRELUDE = `
Add-Type -AssemblyName System.Runtime.WindowsRuntime
$asTask = ([System.WindowsRuntimeSystemExtensions].GetMethods() | Where-Object { $_.Name -eq 'AsTask' -and $_.GetParameters().Count -eq 1 -and $_.GetParameters()[0].ParameterType.Name -eq 'IAsyncOperation\`1' })[0]
function Await($op, $type) { $t = $asTask.MakeGenericMethod($type).Invoke($null, @($op)); $t.Wait(-1) | Out-Null; $t.Result }
[Windows.Security.Credentials.UI.UserConsentVerifier,Windows.Security.Credentials.UI,ContentType=WindowsRuntime] | Out-Null
`;

function powershell(script: string, timeoutMs: number): Promise<string> {
  return new Promise((resolve) => {
    if (process.platform !== "win32") return resolve("");
    const encoded = Buffer.from(script, "utf16le").toString("base64");
    execFile("powershell.exe", ["-NoProfile", "-NonInteractive", "-EncodedCommand", encoded], { windowsHide: true, timeout: timeoutMs }, (_error, stdout) =>
      resolve(String(stdout || "").trim()),
    );
  });
}

/** Windows Hello (face, fingerprint or the Windows PIN) via UserConsentVerifier. */
export async function helloAvailable(): Promise<boolean> {
  const out = await powershell(`${HELLO_PRELUDE}Await ([Windows.Security.Credentials.UI.UserConsentVerifier]::CheckAvailabilityAsync()) ([Windows.Security.Credentials.UI.UserConsentVerifierAvailability])`, 15000);
  return /Available/.test(out) && !/NotAvailable|DeviceNotPresent|NotConfigured|Disabled/.test(out);
}

export async function helloVerify(): Promise<boolean> {
  const out = await powershell(`${HELLO_PRELUDE}Await ([Windows.Security.Credentials.UI.UserConsentVerifier]::RequestVerificationAsync('Unlock GhostVPN')) ([Windows.Security.Credentials.UI.UserConsentVerificationResult])`, 120000);
  return /^Verified$/m.test(out);
}

// ----- One-tap updates from GitHub -----

export const LATEST_API = "https://api.github.com/repos/GhostFaceModz/GhostVPN/releases/latest";

export function newer(remote: string, local: string): boolean {
  const r = remote.split(".").map((part) => Number(part.replace(/\D/g, "")) || 0);
  const l = local.split(".").map((part) => Number(part.replace(/\D/g, "")) || 0);
  for (let i = 0; i < Math.max(r.length, l.length); i += 1) {
    if ((r[i] ?? 0) !== (l[i] ?? 0)) return (r[i] ?? 0) > (l[i] ?? 0);
  }
  return false;
}

export async function latestRelease(): Promise<{ version: string; url: string } | null> {
  const json = JSON.parse(await httpsText(LATEST_API, 15000)) as { tag_name?: string; assets?: Array<{ name: string; browser_download_url: string }> };
  const version = String(json.tag_name || "").replace(/^v/, "");
  const asset = (json.assets ?? []).find((item) => /setup.*\.exe$/i.test(item.name)) ?? (json.assets ?? []).find((item) => item.name.endsWith(".exe"));
  if (!version || !asset) return null;
  return { version, url: asset.browser_download_url };
}

export function download(url: string, onProgress: (fraction: number) => void, redirects = 0): Promise<string> {
  return new Promise((resolve, reject) => {
    if (redirects > 5) return reject(new Error("Too many redirects"));
    https
      .get(url, { headers: { "User-Agent": "GhostVPN" }, timeout: 60000 }, (response) => {
        if ((response.statusCode ?? 0) >= 300 && (response.statusCode ?? 0) < 400 && response.headers.location) {
          response.resume();
          resolve(download(response.headers.location, onProgress, redirects + 1));
          return;
        }
        if ((response.statusCode ?? 500) >= 400) {
          response.resume();
          reject(new Error(`The download didn't start (${response.statusCode}).`));
          return;
        }
        const dir = path.join(os.tmpdir(), "ghostvpn-update");
        fs.mkdirSync(dir, { recursive: true });
        const file = path.join(dir, path.basename(new URL(url).pathname) || "GhostVPN-Setup.exe");
        const out = fs.createWriteStream(file);
        const total = Number(response.headers["content-length"]) || 0;
        let done = 0;
        response.on("data", (chunk: Buffer) => {
          done += chunk.length;
          if (total) onProgress(Math.min(1, done / total));
        });
        response.pipe(out);
        out.on("finish", () => out.close(() => resolve(file)));
        out.on("error", reject);
      })
      .on("error", reject);
  });
}

export function runInstaller(file: string): void {
  const child = spawn(file, [], { detached: true, stdio: "ignore", windowsHide: false });
  child.unref();
}
