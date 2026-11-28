export type Achievement = { id: string; emoji: string; title: string; body: string };

export type Progress = {
  connects: number;
  totalBytes: number;
  adsBlocked: number;
  streakDays: number;
  speedTests: number;
  invites: number;
  nightOwl: boolean;
  overlay: boolean;
  scheduled: boolean;
  family: boolean;
  themed: boolean;
  boosted: boolean;
};

/** Same goals as the Android app. Worked out on the device; nothing is uploaded. */
export const ACHIEVEMENTS: Achievement[] = [
  { id: "first", emoji: "👻", title: "First haunt", body: "Connect for the first time" },
  { id: "regular", emoji: "🔁", title: "Regular", body: "Connect 25 times" },
  { id: "gb1", emoji: "📦", title: "Gigabyte ghost", body: "Protect 1 GB of data" },
  { id: "gb25", emoji: "🚚", title: "Heavy lifter", body: "Protect 25 GB of data" },
  { id: "ads1k", emoji: "🛡️", title: "Ad slayer", body: "1,000 ads blocked on your server" },
  { id: "streak7", emoji: "🔥", title: "Week streak", body: "Use GhostVPN 7 days in a row" },
  { id: "speed", emoji: "⚡", title: "Speed demon", body: "Run a speed test" },
  { id: "night", emoji: "🌙", title: "Night owl", body: "Be connected between midnight and 4am" },
  { id: "gamer", emoji: "🎮", title: "Gamer", body: "Use the ping overlay" },
  { id: "planner", emoji: "⏰", title: "Planner", body: "Set a VPN schedule" },
  { id: "guardian", emoji: "🏠", title: "Guardian", body: "Turn on family filters" },
  { id: "style", emoji: "🎨", title: "Stylish", body: "Pick a new reaper colour" },
  { id: "boost", emoji: "🚀", title: "Boosted", body: "Turn on speed boost" },
  { id: "friend", emoji: "🤝", title: "Bring a friend", body: "Share an invite" },
];

export function unlocked(p: Progress): string[] {
  const out: string[] = [];
  if (p.connects >= 1) out.push("first");
  if (p.connects >= 25) out.push("regular");
  if (p.totalBytes >= 1e9) out.push("gb1");
  if (p.totalBytes >= 25e9) out.push("gb25");
  if (p.adsBlocked >= 1000) out.push("ads1k");
  if (p.streakDays >= 7) out.push("streak7");
  if (p.speedTests >= 1) out.push("speed");
  if (p.nightOwl) out.push("night");
  if (p.overlay) out.push("gamer");
  if (p.scheduled) out.push("planner");
  if (p.family) out.push("guardian");
  if (p.themed) out.push("style");
  if (p.boosted) out.push("boost");
  if (p.invites >= 1) out.push("friend");
  return out;
}

/** Consecutive days up to today (or yesterday) with protected data. Oldest first in. */
export function streak(daily: Array<[string, number]>): number {
  const values = daily.map(([, v]) => v);
  if (values.length && values[values.length - 1] === 0) values.pop();
  let n = 0;
  for (let i = values.length - 1; i >= 0; i -= 1) {
    if (values[i] > 0) n += 1;
    else break;
  }
  return n;
}

export function inWindow(start: number, end: number, minute: number): boolean {
  if (start === end) return false;
  return start < end ? minute >= start && minute < end : minute >= start || minute < end;
}

export function hhmm(minutes: number): string {
  const m = ((minutes % 1440) + 1440) % 1440;
  return `${String(Math.floor(m / 60)).padStart(2, "0")}:${String(m % 60).padStart(2, "0")}`;
}

export const DNS_SERVERS: Record<string, string> = {
  cloudflare: "1.1.1.1, 1.0.0.1",
  quad9: "9.9.9.9, 149.112.112.112",
  google: "8.8.8.8, 8.8.4.4",
};

export function isIpv4(value: string): boolean {
  return /^(25[0-5]|2[0-4]\d|1?\d?\d)(\.(25[0-5]|2[0-4]\d|1?\d?\d)){3}$/.test(value);
}
