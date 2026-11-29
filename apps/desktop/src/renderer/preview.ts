import type { AppState, PeerRow, ServerStats } from "../shared/types";

const day = (offset: number): string => {
  const d = new Date(Date.UTC(2026, 10, 28) - offset * 86_400_000);
  return d.toISOString().slice(0, 10);
};

/** Sample data for ?preview= screenshots only. The live app never shows this. */
export function previewFor(preview: string | null): AppState {
  const base: AppState = {
    phase: "idle",
    profile: null,
    pingMs: null,
    rxBytes: null,
    txBytes: null,
    killSwitch: false,
    startOnBoot: false,
    message: null,
    wireguardInstalled: true,
    mock: false,
    connectOnLaunch: true,
    adBlock: true,
    ghostMode: false,
    gamingMode: false,
    accent: "mint",
    theme: "violet",
    trustedNetworks: [],
    adminUnlocked: false,
    networkName: "",
    serverName: "London",
    location: "London, United Kingdom",
    countryCode: "GB",
    serverReady: true,
    connectedAt: null,
    dataAlertGb: 10,
    monthBytes: 0,
    downBps: 0,
    upBps: 0,
    history: [],
    version: "1.7.0",
    reconnecting: false,
    dropAlerts: true,
    wantOn: false,
    handshakeAgeSec: null,
    leak: { checking: false, ipHidden: null, dnsHidden: null, ip: "" },
    splitExcludes: [],
    lockEnabled: false,
    locked: false,
    helloAvailable: true,
    tourDone: true,
    serverId: "london",
    servers: [{ id: "london", name: "London", location: "London, United Kingdom", host: "server", countryCode: "GB", pingMs: 18, checking: false }],
    usageDaily: Array.from({ length: 14 }, (_, i) => [day(13 - i), [0, 220, 410, 180, 960, 1300, 640, 300, 0, 880, 1500, 1100, 720, 1340][i] * 1_000_000] as [string, number]),
    usageMonthly: [["2026-06", 0], ["2026-07", 0], ["2026-08", 0], ["2026-09", 2_100_000_000], ["2026-10", 9_800_000_000], ["2026-11", 11_400_000_000]],
    me: null,
    deviceAdmin: false,
    update: { checking: false, latest: null, url: null, upToDate: true, progress: null, error: null },
    home: { lat: 53.48, lon: -2.24, city: "Manchester" },
    dnsMode: "ghost",
    customDns: "",
    filters: { family: true, safeSearch: true, malware: true },
    speedBoost: true,
    mtu: 1440,
    schedule: { on: true, start: 22 * 60, end: 7 * 60 },
    overlay: false,
    achievements: ["first", "gb1", "ads1k", "speed", "night", "style", "boost"],
    paused: false,
    banned: false,
  };
  const connected: AppState = {
    ...base,
    phase: "connected",
    profile: { id: "ghostvpn", name: "London", endpoint: "server:51820", gateway: "10.8.0.1", fullTunnel: true },
    pingMs: 18,
    rxBytes: 1_240_000_000,
    txBytes: 186_000_000,
    killSwitch: true,
    ghostMode: true,
    startOnBoot: true,
    trustedNetworks: ["Home Wi-Fi"],
    adminUnlocked: true,
    deviceAdmin: true,
    wantOn: true,
    handshakeAgeSec: 12,
    me: { clientId: "5", name: "DESKTOP-MG0PI17", displayName: "Zane PC", avatar: "bolt", admin: true, capGb: 0, monthBytes: 3_300_000_000, capped: false },
    leak: { checking: false, ipHidden: true, dnsHidden: true, ip: "server" },
    connectedAt: Date.now() - (2 * 3600 + 14 * 60 + 36) * 1000,
    monthBytes: 1_420_000_000,
    downBps: 84_200_000,
    upBps: 21_600_000,
    history: [22, 30, 26, 41, 36, 52, 44, 61, 50, 66, 58, 72, 60, 78, 64, 70, 59, 81, 70, 76, 68, 84, 74, 88],
    splitExcludes: ["192.168.0.0/16", "bbc.co.uk"],
  };
  if (preview === "home-off") return { ...connected, phase: "idle", wantOn: false, pingMs: null, connectedAt: null, downBps: 0, upBps: 0, history: [], rxBytes: null, txBytes: null, leak: base.leak };
  if (preview === "ember") return { ...connected, theme: "ember" };
  if (preview === "ice") return { ...connected, theme: "ice" };
  if (preview === "join") return { ...base, theme: connected.theme, serverReady: true, tourDone: true, message: "This version of GhostVPN can't join the server any more. Download the latest GhostVPN from the Releases page, then open it." };
  if (preview === "welcome") return { ...connected, tourDone: false };
  if (preview === "reconnecting") return { ...connected, phase: "connecting", reconnecting: true, leak: base.leak };
  if (preview === "lock") return { ...connected, lockEnabled: true, locked: true };
  if (preview === "update") return { ...connected, update: { checking: false, latest: "1.5.1", url: "x", upToDate: false, progress: 0.42, error: null } };
  return connected;
}

export const previewStats: ServerStats = {
  ok: true, online: 3, devices: 4, transferBytes: 1_860_000_000, blocked: 1284, queries: 9412,
  blockedSeries: [12, 8, 5, 3, 2, 2, 4, 9, 22, 41, 38, 35, 44, 52, 47, 39, 42, 58, 66, 71, 63, 49, 31, 20],
};

const ago = (seconds: number): string => new Date(Date.now() - seconds * 1000).toISOString();
export const previewPeers: PeerRow[] = [
  { clientId: "2", name: "SM-F946B", displayName: "Zane", avatar: "reaper", admin: true, transferRx: 1_240_000_000, transferTx: 180_000_000, monthBytes: 1_420_000_000, lastHandshake: ago(20) },
  { clientId: "5", name: "DESKTOP-MG0PI17", displayName: "Zane PC", avatar: "bolt", admin: true, you: true, transferRx: 900_000_000, transferTx: 120_000_000, monthBytes: 3_300_000_000, lastHandshake: ago(10) },
  { clientId: "7", name: "Pixel 8", displayName: "Maya", avatar: "cat", capGb: 25, transferRx: 280_000_000, transferTx: 32_000_000, monthBytes: 9_100_000_000, lastHandshake: ago(40) },
  { clientId: "8", name: "Galaxy A54", displayName: "Luis", avatar: "fox", capGb: 10, capped: true, transferRx: 110_000_000, transferTx: 18_000_000, monthBytes: 10_200_000_000, lastHandshake: ago(4000), address: "10.8.0.6" },
  { clientId: "9", name: "iPad", displayName: "Sam", avatar: "moon", paused: true, transferRx: 9_000_000, transferTx: 1_000_000, monthBytes: 120_000_000, lastHandshake: ago(9000), address: "10.8.0.7" },
  { clientId: "10", name: "Unknown laptop", avatar: "skull", banned: true, monthBytes: 0, lastHandshake: null, address: "10.8.0.8" },
];
