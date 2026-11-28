import type { AppState, PeerRow, ServerStats } from "../shared/types";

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
    version: "1.4.0",
  };
  if (!preview) return base;
  const connected: AppState = {
    ...base,
    phase: "connected",
    profile: { id: "ghostvpn", name: "London", endpoint: "london:51820", gateway: "10.8.0.1", fullTunnel: true },
    pingMs: 18,
    rxBytes: 1_240_000_000,
    txBytes: 180_000_000,
    killSwitch: true,
    ghostMode: true,
    startOnBoot: true,
    trustedNetworks: ["Home Wi-Fi"],
    adminUnlocked: true,
    connectedAt: Date.now() - (2 * 3600 + 14 * 60 + 36) * 1000,
    monthBytes: 1_420_000_000,
    downBps: 84_200_000,
    upBps: 21_600_000,
    history: [22, 30, 26, 41, 36, 52, 44, 61, 50, 66, 58, 72, 60, 78, 64, 70, 59, 81, 70, 76, 68, 84, 74, 88],
  };
  if (preview === "home-off") return { ...connected, phase: "idle", pingMs: null, connectedAt: null, downBps: 0, upBps: 0, history: [], rxBytes: null, txBytes: null };
  return connected;
}

export const previewStats: ServerStats = { ok: true, online: 3, devices: 3, transferBytes: 1_860_000_000, blocked: 1284, queries: 9412 };

const ago = (seconds: number): string => new Date(Date.now() - seconds * 1000).toISOString();
export const previewPeers: PeerRow[] = [
  { clientId: "2", name: "Zane", transferRx: 1_240_000_000, transferTx: 180_000_000, lastHandshake: ago(20) },
  { clientId: "4", name: "Maya", transferRx: 280_000_000, transferTx: 32_000_000, lastHandshake: ago(40) },
  { clientId: "5", name: "Luis", transferRx: 110_000_000, transferTx: 18_000_000, lastHandshake: ago(65) },
];
