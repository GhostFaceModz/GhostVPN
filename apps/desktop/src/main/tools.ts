import { execFile } from "node:child_process";
import { promisify } from "node:util";
import { createHash } from "node:crypto";
import { inspectLink, type LinkVerdict } from "../shared/linkCheck";

const exec = promisify(execFile);
let feedUrls = new Set<string>();
let feedHosts = new Set<string>();
let feedAt = 0;
const FEED = "https://openphish.com/feed.txt";

async function refreshFeed(): Promise<void> {
  if (Date.now() - feedAt < 6 * 3600_000 && feedHosts.size) return;
  try {
    const res = await fetch(FEED, { headers: { "User-Agent": "GhostVPN/1.7" } });
    if (!res.ok) return;
    const text = await res.text();
    const urls = new Set<string>();
    const hosts = new Set<string>();
    for (const line of text.split(/\r?\n/)) {
      const item = line.trim().toLowerCase();
      if (!item.startsWith("http")) continue;
      urls.add(item.replace(/\/$/, ""));
      try { hosts.add(new URL(item).hostname.toLowerCase()); } catch { /* skip */ }
    }
    if (urls.size) { feedUrls = urls; feedHosts = hosts; feedAt = Date.now(); }
  } catch { /* heuristics still run */ }
}

export async function checkLink(raw: string): Promise<LinkVerdict> {
  await refreshFeed();
  let host = "";
  let url = raw.trim();
  try {
    const parsed = new URL(/^(https?:)/i.test(url) ? url : `https://${url}`);
    host = parsed.hostname.toLowerCase();
    url = parsed.toString();
  } catch { /* inspect handles it */ }
  const listedUrl = feedUrls.has(url.replace(/\/$/, "").toLowerCase());
  const listedHost = Boolean(host && feedHosts.has(host));
  return inspectLink(raw, listedHost, listedUrl);
}

export async function passwordCount(password: string): Promise<{ count: number; source: string }> {
  if (!password) throw new Error("Type a password first.");
  const sha1 = createHash("sha1").update(password, "utf8").digest("hex").toUpperCase();
  const prefix = sha1.slice(0, 5);
  const suffix = sha1.slice(5);
  const res = await fetch(`https://api.pwnedpasswords.com/range/${prefix}`, {
    headers: { "User-Agent": "GhostVPN/1.7", "Add-Padding": "true" },
  });
  if (!res.ok) throw new Error("The password check didn't finish.");
  const body = await res.text();
  let count = 0;
  for (const line of body.split(/\r?\n/)) {
    const [hash, n] = line.trim().split(":");
    if (hash && hash.toUpperCase() === suffix) { count = Number(n) || 0; break; }
  }
  return { count, source: "Have I Been Pwned (k-anonymity)" };
}

export async function emailBreaches(email: string): Promise<{ email: string; breaches: string[]; source: string }> {
  const clean = email.trim().toLowerCase();
  if (!clean.includes("@") || !clean.split("@")[0] || !clean.split("@")[1]?.includes(".")) {
    throw new Error("That doesn't look like an email address.");
  }
  const res = await fetch(`https://api.xposedornot.com/v1/check-email/${encodeURIComponent(clean)}`, {
    headers: { "User-Agent": "GhostVPN/1.7" },
  });
  if (res.status === 429) throw new Error("Too many checks just now. Try again in a little while.");
  const body = await res.text();
  let json: { breaches?: unknown; Error?: string; status?: string } = {};
  try { json = JSON.parse(body) as typeof json; } catch { /* not found typicallly */ }
  if (json.Error || /not found/i.test(body) && !json.breaches) return { email: clean, breaches: [], source: "XposedOrNot" };
  const names: string[] = [];
  const walk = (item: unknown) => {
    if (typeof item === "string") names.push(item);
    else if (Array.isArray(item)) item.forEach(walk);
    else if (item && typeof item === "object") {
      const rec = item as { name?: string; breach?: string };
      if (rec.name || rec.breach) names.push(String(rec.name || rec.breach));
    }
  };
  walk(json.breaches);
  return { email: clean, breaches: [...new Set(names.filter(Boolean))], source: "XposedOrNot" };
}

export type WifiInfo = {
  ssid: string;
  security: string;
  risk: string;
  signal?: string;
  radio?: string;
  state?: string;
  error?: string;
};

export async function wifiInfo(): Promise<WifiInfo> {
  try {
    const { stdout } = await exec("netsh", ["wlan", "show", "interfaces"], { windowsHide: true, timeout: 8000 });
    const pick = (label: string) => {
      const line = stdout.split(/\r?\n/).find((l) => l.trim().toLowerCase().startsWith(label.toLowerCase()));
      return line?.split(":").slice(1).join(":").trim() || "";
    };
    const ssid = pick("ssid") && pick("ssid") !== pick("bssid") ? pick("ssid") : pick("ssid");
    // netsh prints "SSID" and "BSSID" — take the line that is exactly SSID
    const ssidLine = stdout.split(/\r?\n/).find((l) => /^\s*SSID\s*:/.test(l));
    const name = ssidLine?.split(":").slice(1).join(":").trim() || ssid || "This PC";
    const security = pick("authentication") || "Unknown";
    const signal = pick("signal");
    const radio = pick("radio type") || pick("band");
    const state = pick("state");
    const risk = /open/i.test(security) ? "Open network — anyone nearby can read your traffic if you're not on the VPN."
      : /wep/i.test(security) ? "Outdated security (WEP). Treat this network as unsafe."
      : /wpa3/i.test(security) ? "Modern protection."
      : /wpa2/i.test(security) ? "Fine for everyday use. Keep GhostVPN on in public places."
      : /wpa/i.test(security) ? "Outdated security (WPA). Treat this network as unsafe."
      : state && !/connected/i.test(state) ? "Not connected to Wi-Fi right now."
      : "Couldn't fully read the security type.";
    return { ssid: name || "Wi-Fi", security, risk, signal, radio, state };
  } catch (error) {
    return { ssid: "This PC", security: "Unknown", risk: "Couldn't read the Windows WLAN interface. You may not be on Wi-Fi.", error: error instanceof Error ? error.message : String(error) };
  }
}

const HIGH_PERF = "8c5e7fda-e8bf-4a96-9a85-a6e23a8c635c";
let savedScheme: string | null = null;

function schemeFrom(output: string): string | null {
  const m = output.match(/:\s*([0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12})/);
  return m ? m[1] : null;
}

export async function boostOn(): Promise<{ on: boolean; scheme: string | null; restored?: string }> {
  try {
    const { stdout } = await exec("powercfg", ["/getactivescheme"], { windowsHide: true, timeout: 8000 });
    const current = schemeFrom(stdout);
    if (current && current.toLowerCase() !== HIGH_PERF) savedScheme = current;
    await exec("powercfg", ["/setactive", HIGH_PERF], { windowsHide: true, timeout: 8000 });
    return { on: true, scheme: HIGH_PERF, restored: savedScheme ?? undefined };
  } catch (error) {
    throw new Error("Couldn't switch the Windows power plan. Try running GhostVPN as administrator.");
  }
}

export async function boostOff(): Promise<{ on: boolean }> {
  if (savedScheme) {
    try { await exec("powercfg", ["/setactive", savedScheme], { windowsHide: true, timeout: 8000 }); } catch { /* still clear state */ }
  }
  savedScheme = null;
  return { on: false };
}

export function boostStatus(): { on: boolean; saved: boolean } {
  return { on: Boolean(savedScheme), saved: Boolean(savedScheme) };
}
