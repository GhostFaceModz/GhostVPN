export type InviteLink = {
  host: string;
  port: number;
  code: string;
  pin: string;
};

export type WgSummary = {
  address: string;
  gateway: string;
  endpoint: string;
  endpointHost: string;
  endpointPort: number;
  dns: string;
  fullTunnel: boolean;
  valid: boolean;
};

const CODE_RE = /^[A-Z0-9]{4}-[A-Z0-9]{4}-[A-Z0-9]{4}$/;

export function parseInvite(text: string): InviteLink | null {
  const match = text.match(/ghostvpn:\/\/import\?[^\s]+/i);
  if (!match) return null;
  let url: URL;
  try {
    url = new URL(match[0]);
  } catch {
    return null;
  }
  const host = url.searchParams.get("host")?.trim() ?? "";
  const port = Number(url.searchParams.get("port") || "8443");
  const code = (url.searchParams.get("code") || "").trim().toUpperCase();
  const pin = (url.searchParams.get("pin") || "").trim().toLowerCase();
  if (!host || host.length > 253) return null;
  if (!Number.isInteger(port) || port < 1 || port > 65535) return null;
  if (!CODE_RE.test(code)) return null;
  if (!/^[a-f0-9]{64}$/.test(pin)) return null;
  return { host, port, code, pin };
}

function field(lines: string[], key: string): string {
  const prefix = key.toLowerCase();
  const line = lines.find((item) => item.toLowerCase().startsWith(prefix));
  if (!line) return "";
  const eq = line.indexOf("=");
  if (eq === -1) return "";
  return line.slice(eq + 1).trim();
}

export function gatewayFrom(cidr: string): string {
  const [ip, maskRaw] = cidr.split("/");
  const mask = Number(maskRaw);
  const parts = (ip || "").split(".").map((part) => Number(part));
  if (parts.length !== 4 || parts.some((part) => !Number.isInteger(part) || part < 0 || part > 255)) {
    return "";
  }
  if (!Number.isInteger(mask) || mask < 0 || mask > 32) return "";
  const ipInt = parts.reduce((acc, part) => (acc * 256 + part) >>> 0, 0);
  const maskInt = mask === 0 ? 0 : (0xffffffff << (32 - mask)) >>> 0;
  const gateway = ((ipInt & maskInt) + 1) >>> 0;
  return [24, 16, 8, 0].map((shift) => (gateway >>> shift) & 255).join(".");
}

export function parseWgConfig(text: string): WgSummary {
  const lines = text.split(/\r?\n/).map((line) => line.trim()).filter((line) => line && !line.startsWith("#"));
  const address = field(lines, "Address").split(",")[0]?.trim() ?? "";
  const endpoint = field(lines, "Endpoint");
  const dns = field(lines, "DNS").split(",")[0]?.trim() ?? "";
  const allowed = field(lines, "AllowedIPs");
  const endpointHost = endpoint.replace(/:\d+$/, "").replace(/^\[|\]$/g, "");
  const portMatch = endpoint.match(/:(\d+)$/);
  const endpointPort = portMatch ? Number(portMatch[1]) : 51820;
  const valid =
    lines.includes("[Interface]") &&
    lines.includes("[Peer]") &&
    field(lines, "PrivateKey").length > 0 &&
    endpoint.length > 0;
  return {
    address,
    gateway: gatewayFrom(address),
    endpoint,
    endpointHost,
    endpointPort,
    dns,
    fullTunnel: /(^|,\s*)0\.0\.0\.0\/0(,|$)/.test(allowed.replace(/\s/g, "")),
    valid,
  };
}

export function formatBytes(value: number | null): string {
  if (value === null || !Number.isFinite(value) || value < 0) return "—";
  const units = ["B", "KB", "MB", "GB", "TB"];
  let amount = value;
  let index = 0;
  while (amount >= 1024 && index < units.length - 1) {
    amount /= 1024;
    index += 1;
  }
  const digits = amount >= 100 || index === 0 ? 0 : 1;
  return `${amount.toFixed(digits)} ${units[index]}`;
}

export function formatPing(ms: number | null): string {
  if (ms === null || !Number.isFinite(ms)) return "—";
  return `${Math.max(0, Math.round(ms))} ms`;
}
