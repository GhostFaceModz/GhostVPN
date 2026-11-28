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

/** The one-tap https invite (https://host/i/CODE). Returns the code, or null. */
export function parseWebInvite(text: string): string | null {
  const match = text.match(/https:\/\/[A-Za-z0-9.-]+(?::\d+)?\/i\/([A-Za-z0-9]{4}-[A-Za-z0-9]{4}-[A-Za-z0-9]{4})/i);
  const code = match?.[1]?.toUpperCase() ?? "";
  return CODE_RE.test(code) ? code : null;
}

export function looksLikeInvite(text: string): boolean {
  return parseInvite(text) !== null || parseWebInvite(text) !== null;
}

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
  // wg-easy hands out /32 addresses; the server is the .1 of the /24 they live in.
  if (mask > 24) return gatewayFrom(`${ip}/24`);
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

function ipToInt(ip: string): number | null {
  const parts = ip.split(".").map((part) => Number(part));
  if (parts.length !== 4 || parts.some((part) => !Number.isInteger(part) || part < 0 || part > 255)) return null;
  return parts.reduce((acc, part) => (acc * 256 + part) >>> 0, 0);
}

function intToIp(value: number): string {
  return [24, 16, 8, 0].map((shift) => (value >>> shift) & 255).join(".");
}

/** Parses "1.2.3.4" or "1.2.3.0/24" into [start, prefix]; null if it isn't IPv4. */
export function parseCidr(text: string): [number, number] | null {
  const [ip, maskRaw] = text.trim().split("/");
  const start = ipToInt(ip ?? "");
  const mask = maskRaw === undefined ? 32 : Number(maskRaw);
  if (start === null || !Number.isInteger(mask) || mask < 0 || mask > 32) return null;
  const maskInt = mask === 0 ? 0 : (0xffffffff << (32 - mask)) >>> 0;
  return [(start & maskInt) >>> 0, mask];
}

/**
 * Split tunnelling for WireGuard on Windows: AllowedIPs = 0.0.0.0/0 minus the excluded
 * ranges, as the smallest list of CIDRs. Traffic to an excluded range then uses the
 * normal connection. The tunnel's own subnet (the server and DNS) is always kept.
 */
export function allowedIpsExcluding(excludes: string[], keep: string[] = ["10.8.0.0/24"]): string[] {
  const blocks = excludes.map(parseCidr).filter((item): item is [number, number] => item !== null);
  const kept = keep.map(parseCidr).filter((item): item is [number, number] => item !== null);
  const overlaps = (a: [number, number], b: [number, number]): boolean => {
    const mask = Math.min(a[1], b[1]);
    const m = mask === 0 ? 0 : (0xffffffff << (32 - mask)) >>> 0;
    return ((a[0] & m) >>> 0) === ((b[0] & m) >>> 0);
  };
  const inside = (inner: [number, number], outer: [number, number]): boolean => inner[1] >= outer[1] && overlaps(inner, outer);
  const out: string[] = [];
  const walk = (block: [number, number]): void => {
    if (kept.some((k) => inside(block, k))) {
      out.push(`${intToIp(block[0])}/${block[1]}`);
      return;
    }
    const hit = blocks.filter((b) => overlaps(b, block));
    if (hit.length === 0) {
      out.push(`${intToIp(block[0])}/${block[1]}`);
      return;
    }
    const fullyExcluded = hit.some((b) => inside(block, b));
    if (fullyExcluded && !kept.some((k) => overlaps(k, block))) return;
    const next = block[1] + 1;
    walk([block[0], next]);
    walk([(block[0] + 2 ** (32 - next)) >>> 0, next]);
  };
  walk([0, 0]);
  return out;
}
