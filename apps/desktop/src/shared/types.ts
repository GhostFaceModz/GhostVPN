export type TunnelPhase = "idle" | "connecting" | "connected" | "error";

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
};

export type ImportResult = {
  ok: boolean;
  message?: string;
  state: AppState;
};
