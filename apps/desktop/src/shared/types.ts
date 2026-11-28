export type TunnelPhase = "idle" | "connecting" | "connected" | "disconnecting" | "error";

export type ProfileSummary = {
  id: string;
  name: string;
  endpoint: string;
  gateway: string;
  fullTunnel: boolean;
};

export type AppState = {
  phase: TunnelPhase;
  profile: ProfileSummary | null;
  pingMs: number | null;
  rxBytes: number | null;
  txBytes: number | null;
  killSwitch: boolean;
  startOnBoot: boolean;
  message: string | null;
  wireguardInstalled: boolean;
  mock: boolean;
  connectOnLaunch: boolean;
  adBlock: boolean;
  ghostMode: boolean;
  gamingMode: boolean;
  accent: "mint" | "violet" | "cyan";
  trustedNetworks: string[];
  adminUnlocked: boolean;
  networkName: string;
  serverName: string;
  location: string;
  countryCode: string;
  serverReady: boolean;
  connectedAt: number | null;
  dataAlertGb: number;
  monthBytes: number;
  downBps: number;
  upBps: number;
  history: number[];
  version: string;
};

export type ServerStats = {
  ok: boolean;
  serverName?: string;
  online?: number;
  devices?: number;
  transferBytes?: number;
  blocked?: number | null;
  queries?: number | null;
};

export type PeerRow = {
  clientId: string;
  name: string;
  transferRx?: number;
  transferTx?: number;
  lastHandshake?: string | null;
  blocked?: boolean;
  enabled?: boolean;
};

export type ImportResult = {
  ok: boolean;
  message?: string;
  state: AppState;
};
