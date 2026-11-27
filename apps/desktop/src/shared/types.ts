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
};

export type ImportResult = {
  ok: boolean;
  message?: string;
  state: AppState;
};
