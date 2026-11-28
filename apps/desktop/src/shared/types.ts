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
  theme: ThemeId;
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
  // v1.5
  reconnecting: boolean;
  dropAlerts: boolean;
  wantOn: boolean;
  handshakeAgeSec: number | null;
  leak: LeakState;
  splitExcludes: string[];
  lockEnabled: boolean;
  locked: boolean;
  helloAvailable: boolean;
  tourDone: boolean;
  serverId: string;
  servers: ServerView[];
  usageDaily: Array<[string, number]>;
  usageMonthly: Array<[string, number]>;
  me: MeInfo | null;
  deviceAdmin: boolean;
  update: UpdateInfo;
  // v1.6
  home: GeoSpot | null;
  dnsMode: DnsMode;
  customDns: string;
  filters: Filters;
  speedBoost: boolean;
  mtu: number;
  schedule: ScheduleInfo;
  overlay: boolean;
  achievements: string[];
  paused: boolean;
  banned: boolean;
};

export type DnsMode = "ghost" | "cloudflare" | "quad9" | "google" | "custom";
export type Filters = { family: boolean; safeSearch: boolean; malware: boolean };
export type GeoSpot = { lat: number; lon: number; city: string };
export type ScheduleInfo = { on: boolean; start: number; end: number };

export type ThemeId = "violet" | "ember" | "ice";

export type LeakState = { checking: boolean; ipHidden: boolean | null; dnsHidden: boolean | null; ip: string };

export type ServerView = { id: string; name: string; location: string; host: string; countryCode: string; pingMs: number | null; checking: boolean };

export type MeInfo = { clientId: string; name: string; displayName: string; avatar: string; admin: boolean; capGb: number; monthBytes: number; capped: boolean; paused?: boolean; banned?: boolean };

export type UpdateInfo = {
  checking: boolean;
  latest: string | null;
  url: string | null;
  upToDate: boolean;
  progress: number | null;
  error: string | null;
};

export type ServerStats = {
  ok: boolean;
  serverName?: string;
  online?: number;
  devices?: number;
  transferBytes?: number;
  blocked?: number | null;
  queries?: number | null;
  blockedSeries?: number[];
  queriesSeries?: number[];
};

export type PeerRow = {
  clientId: string;
  name: string;
  transferRx?: number;
  transferTx?: number;
  lastHandshake?: string | null;
  blocked?: boolean;
  enabled?: boolean;
  displayName?: string;
  avatar?: string;
  admin?: boolean;
  capGb?: number;
  capped?: boolean;
  monthBytes?: number;
  you?: boolean;
  online?: boolean;
  address?: string;
  paused?: boolean;
  banned?: boolean;
};

export type ImportResult = {
  ok: boolean;
  message?: string;
  state: AppState;
};
