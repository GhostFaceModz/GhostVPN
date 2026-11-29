import { app, BrowserWindow, clipboard, dialog, ipcMain, Menu, nativeImage, Notification, screen, shell, Tray } from "electron";
import { execFile } from "node:child_process";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { BAKED, serverReady } from "../shared/baked";
import type { AppState, DnsMode, Filters, GeoSpot, ImportResult, LeakState, MeInfo, ProfileSummary, ScheduleInfo, ServerView, ThemeId, TunnelPhase, UpdateInfo } from "../shared/types";
import { ACHIEVEMENTS, DNS_SERVERS, inWindow, isIpv4, streak, unlocked } from "../shared/achievements";
import { allowedIpsExcluding, looksLikeInvite, parseWebInvite, parseWgConfig } from "../shared/wg";
import { deviceHeaders } from "./deviceauth";
import { checkPin, download, hashPin, helloAvailable, helloVerify, latestRelease, newer, publicIpAny, resolveAd, resolveExcludes, runInstaller, tcpPing } from "./extras";
import { inviteFromText, InviteError, requestPinned } from "./invite";
import { buildInterfaceConfig, enrollDevice, loadOrCreateKeys, speedTest } from "./session";
import { createTunnel, TunnelError, type TunnelDriver } from "./tunnel";
import { boostOff, boostOn, boostStatus, checkLink, emailBreaches, passwordCount, wifiInfo } from "./tools";

type Profile = ProfileSummary & { configText: string; connectedAt?: number };

type Persisted = {
  profile: Profile | null;
  killSwitch: boolean;
  startOnBoot: boolean;
  connectOnLaunch: boolean;
  adBlock: boolean;
  ghostMode: boolean;
  gamingMode: boolean;
  accent: "mint" | "violet" | "cyan";
  trustedNetworks: string[];
  /** Only true once the user adds a trusted network themselves. Old lists never block connect-on-open. */
  trustedActive: boolean;
  adminToken: string;
  dataAlertGb: number;
  monthKey: string;
  monthBytes: number;
  alerted: boolean;
  theme: ThemeId;
  dropAlerts: boolean;
  wantOn: boolean;
  splitExcludes: string[];
  resolvedExcludes: string[];
  lockSalt: string;
  lockHash: string;
  tourDone: boolean;
  serverId: string;
  usageDaily: Record<string, number>;
  // v1.6
  home: GeoSpot | null;
  dnsMode: DnsMode;
  customDns: string;
  filters: Filters;
  speedBoost: boolean;
  schedule: ScheduleInfo;
  overlay: boolean;
  achievements: string[];
  connects: number;
  speedTests: number;
  invites: number;
  nightOwl: boolean;
  overlayUsed: boolean;
};

const tunnel: TunnelDriver = createTunnel();
let phase: TunnelPhase = "idle";
let pingMs: number | null = null;
let rxBytes: number | null = null;
let txBytes: number | null = null;
let message: string | null = null;
let networkName = "";
let windowRef: BrowserWindow | null = null;
let tray: Tray | null = null;
let lastTransfer = { rx: 0, tx: 0, seen: false };
let rateSample = { rx: 0, tx: 0, at: 0 };
let downBps = 0;
let upBps = 0;
let history: number[] = [];
let tick = 0;
const defaults: Persisted = {
  profile: null,
  killSwitch: false,
  startOnBoot: false,
  connectOnLaunch: true,
  adBlock: true,
  ghostMode: false,
  gamingMode: false,
  accent: "mint",
  trustedNetworks: [],
  trustedActive: false,
  adminToken: "",
  dataAlertGb: 50,
  monthKey: "",
  monthBytes: 0,
  alerted: false,
  theme: "violet",
  dropAlerts: true,
  wantOn: false,
  splitExcludes: [],
  resolvedExcludes: [],
  lockSalt: "",
  lockHash: "",
  tourDone: false,
  serverId: "london",
  usageDaily: {},
  home: null,
  dnsMode: "ghost",
  customDns: "",
  filters: { family: false, safeSearch: false, malware: true },
  speedBoost: false,
  schedule: { on: false, start: 22 * 60, end: 7 * 60 },
  overlay: false,
  achievements: [],
  connects: 0,
  speedTests: 0,
  invites: 0,
  nightOwl: false,
  overlayUsed: false,
};
let overlayWindow: BrowserWindow | null = null;
let lastScheduleWant: boolean | null = null;
let blockedTotal = 0;

let reconnecting = false;
let handshakeAgeSec: number | null = null;
let failedPings = 0;
let leak: LeakState = { checking: false, ipHidden: null, dnsHidden: null, ip: "" };
let lastLeakAt = 0;
let me: MeInfo | null = null;
let unlockedSession = false;
let hello = false;
let update: UpdateInfo = { checking: false, latest: null, url: null, upToDate: false, progress: null, error: null };
let serverPing: number | null = null;
let serverPingChecking = false;

function storePath(): string {
  return path.join(app.getPath("userData"), "ghostvpn-state.json");
}

function confPath(): string {
  return path.join(app.getPath("userData"), "ghostvpn.conf");
}

function load(): Persisted {
  try {
    const parsed = JSON.parse(fs.readFileSync(storePath(), "utf8")) as Persisted;
    const profile = parsed.profile ?? null;
    // 1.4 saved the gateway from a /32 address (the PC itself), so ping showed nothing useful.
    if (profile) profile.gateway = parseWgConfig(profile.configText).gateway || profile.gateway;
    // Before 1.7.3 a saved trusted network silently kept people disconnected on launch. Lists saved by older builds are dropped.
    const trustedActive = parsed.trustedActive === true;
    return { ...defaults, ...parsed, profile, trustedActive, trustedNetworks: trustedActive ? parsed.trustedNetworks ?? [] : [], usageDaily: parsed.usageDaily ?? {} };
  } catch {
    return { ...defaults };
  }
}

let persisted: Persisted = { ...defaults };

function save(): void {
  fs.mkdirSync(path.dirname(storePath()), { recursive: true });
  fs.writeFileSync(storePath(), JSON.stringify(persisted, null, 2), { mode: 0o600 });
  if (persisted.profile) {
    fs.writeFileSync(confPath(), effectiveText(persisted.profile.configText).replace(/\r\n/g, "\n"), { mode: 0o600 });
  }
}

/** The config WireGuard actually runs: split-tunnel excludes carved out of AllowedIPs. */
function effectiveText(configText: string): string {
  if (persisted.splitExcludes.length === 0 || persisted.resolvedExcludes.length === 0) return configText;
  const allowed = [...allowedIpsExcluding(persisted.resolvedExcludes), "::/0"].join(", ");
  return configText.replace(/^AllowedIPs\s*=.*$/m, `AllowedIPs = ${allowed}`);
}

function dayKey(offset = 0): string {
  const date = new Date(Date.now() - offset * 86_400_000);
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}-${String(date.getDate()).padStart(2, "0")}`;
}

function usageDaily(days = 14): Array<[string, number]> {
  return Array.from({ length: days }, (_, index) => {
    const key = dayKey(days - 1 - index);
    return [key, persisted.usageDaily[key] ?? 0] as [string, number];
  });
}

function usageMonthly(months = 6): Array<[string, number]> {
  const now = new Date();
  return Array.from({ length: months }, (_, index) => {
    const date = new Date(now.getFullYear(), now.getMonth() - (months - 1 - index), 1);
    const key = `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, "0")}`;
    const total = Object.entries(persisted.usageDaily).filter(([day]) => day.startsWith(key)).reduce((sum, [, value]) => sum + value, 0);
    return [key, total] as [string, number];
  });
}

function servers(): ServerView[] {
  return [{ id: "london", name: BAKED.serverName, location: BAKED.location, host: BAKED.host, countryCode: BAKED.countryCode, pingMs: serverPing, checking: serverPingChecking }];
}

function notify(title: string, body: string): void {
  if (!persisted.dropAlerts || !Notification.isSupported()) return;
  try {
    new Notification({ title, body, icon: brandFile("app-icon.png", "app-icon-1024.png"), silent: false }).show();
  } catch {
    // Notifications are best effort.
  }
}

function summary(profile: Profile | null): ProfileSummary | null {
  if (!profile) return null;
  return {
    id: profile.id,
    name: profile.name,
    endpoint: profile.endpoint,
    gateway: profile.gateway,
    fullTunnel: profile.fullTunnel,
  };
}

function snapshot(): AppState {
  return {
    phase,
    profile: summary(persisted.profile),
    pingMs,
    rxBytes,
    txBytes,
    killSwitch: persisted.killSwitch,
    startOnBoot: persisted.startOnBoot,
    message,
    wireguardInstalled: tunnel.wireguardInstalled(),
    mock: tunnel.mock,
    connectOnLaunch: persisted.connectOnLaunch,
    adBlock: persisted.adBlock,
    ghostMode: persisted.ghostMode,
    gamingMode: persisted.gamingMode,
    accent: persisted.accent,
    theme: persisted.theme,
    trustedNetworks: persisted.trustedNetworks,
    adminUnlocked: Boolean(persisted.adminToken) || Boolean(me?.admin),
    networkName,
    serverName: BAKED.serverName,
    location: BAKED.location,
    countryCode: BAKED.countryCode,
    serverReady: serverReady(),
    connectedAt: persisted.profile?.connectedAt ?? null,
    dataAlertGb: persisted.dataAlertGb,
    monthBytes: persisted.monthBytes,
    downBps,
    upBps,
    history,
    version: app.getVersion(),
    reconnecting,
    dropAlerts: persisted.dropAlerts,
    wantOn: persisted.wantOn,
    handshakeAgeSec,
    leak,
    splitExcludes: persisted.splitExcludes,
    lockEnabled: Boolean(persisted.lockHash),
    locked: Boolean(persisted.lockHash) && !unlockedSession,
    helloAvailable: hello,
    tourDone: persisted.tourDone,
    serverId: persisted.serverId,
    servers: servers(),
    usageDaily: usageDaily(),
    usageMonthly: usageMonthly(),
    me,
    deviceAdmin: Boolean(me?.admin),
    update,
    home: persisted.home,
    dnsMode: persisted.dnsMode,
    customDns: persisted.customDns,
    filters: persisted.filters,
    speedBoost: persisted.speedBoost,
    mtu: mtuValue(),
    schedule: persisted.schedule,
    overlay: Boolean(overlayWindow) || persisted.overlay,
    achievements: persisted.achievements,
    paused: Boolean(me?.paused),
    banned: Boolean(me?.banned),
  };
}

function mtuValue(): number {
  // Speed boost: a PC on Wi-Fi or Ethernet has a 1500-byte path, so 1440 fits WireGuard over IPv4.
  return persisted.gamingMode ? 1280 : persisted.speedBoost ? 1440 : 1420;
}

function dnsValue(gateway: string): string {
  const ghost = gateway || "10.8.0.1";
  if (persisted.dnsMode === "custom") {
    const ips = persisted.customDns.split(/[\s,]+/).filter(isIpv4);
    return ips.length ? ips.join(", ") : ghost;
  }
  if (persisted.dnsMode !== "ghost") return DNS_SERVERS[persisted.dnsMode] ?? ghost;
  const filtering = persisted.adBlock || persisted.ghostMode || persisted.filters.family || persisted.filters.safeSearch;
  return filtering ? ghost : "1.1.1.1";
}

function broadcast(): void {
  const state = snapshot();
  windowRef?.webContents.send("state", state);
  overlayWindow?.webContents.send("state", state);
  refreshTray();
}

function friendly(error: unknown): string {
  if (error instanceof InviteError && /no longer accepted/i.test(error.message)) {
    return "This version of GhostVPN can't join the server any more. Download the latest GhostVPN from the Releases page, then open it.";
  }
  if (error instanceof TunnelError || error instanceof InviteError) return error.message;
  if (error instanceof Error && error.message) return error.message;
  return "Something went wrong with the tunnel.";
}

async function refreshStatus(): Promise<void> {
  if (!persisted.profile || phase === "connecting" || phase === "disconnecting") return;
  if (reconnecting) return;
  const status = await tunnel.status();
  if (status.running) {
    phase = "connected";
    rxBytes = status.rx;
    txBytes = status.tx;
    handshakeAgeSec = status.handshake ? Math.max(0, Math.floor(Date.now() / 1000) - status.handshake) : null;
    if (tick++ % 3 === 0 || pingMs === null) {
      // ICMP to the server's tunnel address, then TCP to its DNS port if ICMP is filtered.
      const gateway = persisted.profile.gateway;
      const measured = (await tunnel.ping(gateway)) ?? (await tcpPing(gateway, 53, 2500));
      pingMs = measured;
      failedPings = measured === null ? failedPings + 1 : 0;
      const stale = handshakeAgeSec !== null && handshakeAgeSec > 185;
      if (persisted.wantOn && !tunnel.mock && (failedPings >= 4 || (stale && failedPings >= 2))) {
        void handleDrop("The tunnel stopped answering.");
        return;
      }
    }
    if (Date.now() - lastLeakAt > (leak.ipHidden ? 300_000 : 20_000) && !leak.checking) void runLeak();
    const rx = status.rx ?? 0;
    const tx = status.tx ?? 0;
    const now = Date.now();
    if (rateSample.at > 0 && rx >= rateSample.rx && tx >= rateSample.tx) {
      const seconds = Math.max(0.5, (now - rateSample.at) / 1000);
      downBps = ((rx - rateSample.rx) * 8) / seconds;
      upBps = ((tx - rateSample.tx) * 8) / seconds;
      history = [...history, downBps / 1_000_000].slice(-40);
    }
    rateSample = { rx, tx, at: now };
    const month = new Date().toISOString().slice(0, 7);
    if (persisted.monthKey !== month) {
      persisted.monthKey = month;
      persisted.monthBytes = 0;
      persisted.alerted = false;
    }
    const delta = Math.max(0, rx - lastTransfer.rx) + Math.max(0, tx - lastTransfer.tx);
    if (lastTransfer.seen) {
      persisted.monthBytes += delta;
      const today = dayKey();
      persisted.usageDaily[today] = (persisted.usageDaily[today] ?? 0) + delta;
      if (tick % 30 === 0) pruneUsage();
    }
    lastTransfer = { rx, tx, seen: true };
    if (persisted.dataAlertGb > 0 && persisted.monthBytes > persisted.dataAlertGb * 1_000_000_000 && !persisted.alerted) {
      persisted.alerted = true;
      message = `Monthly data passed ${persisted.dataAlertGb} GB.`;
    }
  } else if (phase === "connected") {
    phase = "idle";
    pingMs = null;
    resetRates();
    if (persisted.wantOn) {
      void handleDrop("The tunnel service stopped.");
      return;
    }
  }
  broadcast();
}

function pruneUsage(): void {
  const cutoff = dayKey(400);
  for (const key of Object.keys(persisted.usageDaily)) if (key < cutoff) delete persisted.usageDaily[key];
  save();
}

/** Auto-reconnect with backoff, with a notification when it drops and when it's back. */
async function handleDrop(reason: string): Promise<void> {
  if (reconnecting) return;
  reconnecting = true;
  phase = "connecting";
  pingMs = null;
  failedPings = 0;
  notify("GhostVPN dropped", `${reason} Reconnecting…`);
  broadcast();
  const delays = [1000, 3000, 6000, 12000, 20000, 30000];
  for (let attempt = 0; persisted.wantOn; attempt += 1) {
    try {
      await tunnel.connect(confPath());
      const status = await tunnel.status();
      if (status.running) {
        phase = "connected";
        reconnecting = false;
        if (persisted.profile) persisted.profile.connectedAt = Date.now();
        resetRates();
        leak = { checking: false, ipHidden: null, dnsHidden: null, ip: "" };
        lastLeakAt = 0;
        save();
        notify("GhostVPN is back", "You're protected again.");
        broadcast();
        return;
      }
    } catch (error) {
      message = friendly(error);
    }
    await new Promise((resolve) => setTimeout(resolve, delays[Math.min(attempt, delays.length - 1)]));
  }
  reconnecting = false;
  phase = "idle";
  broadcast();
}

/** IP and DNS leak check. Retries so a fresh tunnel isn't reported as leaking. */
async function runLeak(): Promise<LeakState> {
  if (phase !== "connected") {
    leak = { checking: false, ipHidden: null, dnsHidden: null, ip: "" };
    return leak;
  }
  leak = { ...leak, checking: true };
  broadcast();
  let hidden = false;
  let ip = "";
  for (let attempt = 0; attempt < 4 && phase === "connected"; attempt += 1) {
    let inTunnel = false;
    if (serverReady()) {
      try {
        const who = await requestPinned(invite(), os.hostname(), { path: "/v1/whoami", method: "GET" });
        inTunnel = Boolean(who.inTunnel);
        ip = String(who.ip || ip);
      } catch {
        // fall back to the public IP services
      }
    }
    const seen = await publicIpAny();
    if (seen) ip = seen;
    hidden = inTunnel || (ip !== "" && ip === BAKED.host);
    if (hidden) break;
    await new Promise((resolve) => setTimeout(resolve, 3000));
  }
  const ad = await resolveAd();
  leak = {
    checking: false,
    ipHidden: phase === "connected" ? hidden : null,
    dnsHidden: phase === "connected" ? (persisted.adBlock ? ad === "0.0.0.0" || ad === "" : hidden) : null,
    ip,
  };
  lastLeakAt = Date.now();
  broadcast();
  return leak;
}

function invite(): { host: string; port: number; code: string; pin: string } {
  return { host: BAKED.host, port: BAKED.port, code: BAKED.groupCode, pin: BAKED.certPin };
}

/** Admin calls: signed by this device's key when it's an admin device, else the token. */
function adminRequest(route: string, method: "GET" | "POST" | "DELETE", json?: unknown): ReturnType<typeof requestPinned> {
  const config = persisted.profile?.configText;
  if (me?.admin && config) {
    return requestPinned(invite(), os.hostname(), { path: route, method, json: method === "POST" ? json ?? {} : undefined, headers: deviceHeaders(config, method, route) });
  }
  if (!persisted.adminToken) throw new InviteError("This device isn't an admin yet. Promote it from an admin device, or paste the admin token.");
  return requestPinned(invite(), os.hostname(), { path: route, method, json: method === "POST" ? json ?? {} : undefined, token: persisted.adminToken });
}

async function refreshMe(body?: Record<string, unknown>): Promise<MeInfo | null> {
  const config = persisted.profile?.configText;
  if (!config || !serverReady()) return me;
  try {
    const method = body ? "POST" : "GET";
    const reply = await requestPinned(invite(), os.hostname(), { path: "/v1/me", method, json: body, headers: deviceHeaders(config, method, "/v1/me") });
    me = {
      clientId: String(reply.clientId ?? ""),
      name: String(reply.name ?? ""),
      displayName: String(reply.displayName ?? ""),
      avatar: String(reply.avatar ?? "ghost"),
      admin: Boolean(reply.admin),
      capGb: Number(reply.capGb ?? 0),
      monthBytes: Number(reply.monthBytes ?? 0),
      capped: Boolean(reply.capped),
      paused: Boolean(reply.paused),
      banned: Boolean(reply.banned),
    };
  } catch (error) {
    if (body) throw error;
  }
  broadcast();
  return me;
}

async function pingServer(): Promise<void> {
  if (!serverReady()) return;
  serverPingChecking = true;
  broadcast();
  const samples: number[] = [];
  for (let i = 0; i < 3; i += 1) {
    const value = await tcpPing(BAKED.host, BAKED.port, 3000);
    if (value !== null) samples.push(value);
  }
  serverPing = samples.length ? Math.min(...samples) : null;
  serverPingChecking = false;
  broadcast();
}

/** Rewrites DNS and MTU in the saved config after a settings change, and reconnects if the tunnel is up. */
async function applyPreferences(): Promise<void> {
  const profile = persisted.profile;
  if (!profile) return;
  const dnsLine = `DNS = ${dnsValue(profile.gateway)}`;
  const mtuLine = `MTU = ${mtuValue()}`;
  let text = profile.configText;
  text = /^DNS\s*=.*$/m.test(text) ? text.replace(/^DNS\s*=.*$/m, dnsLine) : text.replace(/^(Address\s*=.*)$/m, `$1\n${dnsLine}`);
  text = /^MTU\s*=.*$/m.test(text) ? text.replace(/^MTU\s*=.*$/m, mtuLine) : text.replace(/^(Address\s*=.*)$/m, `$1\n${mtuLine}`);
  const before = effectiveText(profile.configText);
  if (persisted.splitExcludes.length) persisted.resolvedExcludes = await resolveExcludes(persisted.splitExcludes);
  if (text === profile.configText && effectiveText(text) === before) return;
  profile.configText = text;
  save();
  if (phase === "connected") {
    try {
      await tunnel.connect(confPath());
    } catch (error) {
      message = friendly(error);
    }
  }
}

async function applyKillSwitch(next: boolean): Promise<void> {
  try {
    if (persisted.profile) {
      await tunnel.setKillSwitch(next, endpointHost(persisted.profile.endpoint), endpointPort(persisted.profile.endpoint));
    }
    persisted.killSwitch = next;
    message = null;
    save();
  } catch (error) {
    message = friendly(error);
  }
}

function resetRates(): void {
  rateSample = { rx: 0, tx: 0, at: 0 };
  downBps = 0;
  upBps = 0;
  history = [];
}

async function ensureEnrolled(): Promise<void> {
  if (persisted.profile) return;
  const keys = loadOrCreateKeys(path.join(app.getPath("userData"), "device-keys.json"));
  const session = await enrollDevice(os.hostname(), keys.publicKey);
  const mtu = persisted.gamingMode ? 1280 : session.mtu || 1420;
  const configText = buildInterfaceConfig(keys.privateKey, session, persisted.adBlock, mtu);
  const parsed = parseWgConfig(configText);
  persisted.profile = {
    id: "ghostvpn",
    name: session.serverName || BAKED.serverName,
    endpoint: parsed.endpoint,
    gateway: parsed.gateway,
    fullTunnel: parsed.fullTunnel,
    configText,
  };
  save();
  void refreshMe();
}

async function connect(): Promise<AppState> {
  if (phase === "connecting") return snapshot();
  persisted.wantOn = true;
  phase = "connecting";
  message = null;
  broadcast();
  try {
    await ensureEnrolled();
  } catch (error) {
    phase = "error";
    message = friendly(error);
    broadcast();
    return snapshot();
  }
  if (!persisted.profile) {
    phase = "error";
    message = "The tunnel isn't ready yet.";
    broadcast();
    return snapshot();
  }
  try {
    if (persisted.splitExcludes.length) persisted.resolvedExcludes = await resolveExcludes(persisted.splitExcludes);
    save();
    await tunnel.connect(confPath());
    if (persisted.startOnBoot) await tunnel.setServiceStart("auto");
    phase = "connected";
    failedPings = 0;
    leak = { checking: false, ipHidden: null, dnsHidden: null, ip: "" };
    lastLeakAt = Date.now() - 17_000; // first check ~3 s after connecting
    if (persisted.profile) persisted.profile.connectedAt = Date.now();
    persisted.connects += 1;
    save();
    checkAchievements();
    if (persisted.killSwitch) {
      await tunnel.setKillSwitch(
        true,
        endpointHost(persisted.profile.endpoint),
        endpointPort(persisted.profile.endpoint),
      );
    }
  } catch (error) {
    phase = "error";
    message = friendly(error);
  }
  broadcast();
  return snapshot();
}

async function disconnect(): Promise<AppState> {
  persisted.wantOn = false;
  save();
  if (reconnecting) {
    reconnecting = false;
    phase = "idle";
    broadcast();
    return snapshot();
  }
  if (phase === "connecting" || phase === "disconnecting") return snapshot();
  phase = "disconnecting";
  broadcast();
  try {
    await tunnel.disconnect(persisted.startOnBoot);
    phase = "idle";
    pingMs = null;
    resetRates();
    leak = { checking: false, ipHidden: null, dnsHidden: null, ip: "" };
    message = persisted.killSwitch
      ? "Disconnected. If the kill switch is still holding traffic, turn it off in Settings or connect again."
      : null;
  } catch (error) {
    phase = "error";
    message = friendly(error);
  }
  broadcast();
  return snapshot();
}

async function importText(text: string): Promise<ImportResult> {
  const trimmed = text.trim();
  try {
    let config = trimmed;
    let name = "GhostVPN";
    const webCode = parseWebInvite(trimmed);
    if (webCode || /ghostvpn:\/\/import/i.test(trimmed)) {
      if (webCode && !serverReady()) throw new InviteError("This build isn't linked to the London server yet. Update GhostVPN.");
      const invite = webCode ? { host: BAKED.host, port: BAKED.port, code: webCode, pin: BAKED.certPin } : inviteFromText(trimmed);
      const redeemed = await requestPinned(invite, os.hostname());
      config = redeemed.config;
      name = redeemed.serverName;
    }
    const parsed = parseWgConfig(config);
    if (!parsed.valid) {
      throw new InviteError("That file isn't a WireGuard config GhostVPN can use.");
    }
    if (persisted.killSwitch && !parsed.fullTunnel) {
      throw new InviteError("The kill switch needs a full tunnel (AllowedIPs 0.0.0.0/0). This config doesn't send everything through WireGuard.");
    }
    persisted.profile = {
      id: "ghostvpn",
      name,
      endpoint: parsed.endpoint,
      gateway: parsed.gateway,
      fullTunnel: parsed.fullTunnel,
      configText: config,
    };
    message = null;
    if (phase !== "connected") phase = "idle";
    save();
    broadcast();
    return { ok: true, state: snapshot() };
  } catch (error) {
    message = friendly(error);
    if (phase !== "connected" && phase !== "connecting") phase = "error";
    broadcast();
    return { ok: false, message: message ?? undefined, state: snapshot() };
  }
}

/** An invite arrived (tapped link, pasted, or found on the clipboard): redeem it and connect. */
async function joinLink(text: string): Promise<ImportResult> {
  const result = await importText(text);
  if (result.ok) {
    void refreshMe();
    void connect();
  }
  return result;
}

const GHOST_APP_URLS = ["https://ghostflix.uk", "https://ghostgames.app/ghostgames/", "https://ghostchat.pro", "https://ghostapps.org"];

function endpointHost(endpoint: string): string {
  return endpoint.replace(/:\d+$/, "").replace(/^\[|\]$/g, "");
}

function endpointPort(endpoint: string): number {
  const match = endpoint.match(/:(\d+)$/);
  return match ? Number(match[1]) : 51820;
}

function createWindow(): void {
  const win = new BrowserWindow({
    width: 1100,
    height: 760,
    minWidth: 960,
    minHeight: 640,
    title: "GhostVPN",
    backgroundColor: "#07080d",
    icon: brandFile("app-icon.png", "app-icon-1024.png"),
    autoHideMenuBar: true,
    webPreferences: {
      preload: path.join(__dirname, "preload.js"),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: true,
    },
  });
  windowRef = win;
  win.removeMenu();
  if (process.env.GHOSTVPN_DEV === "1") {
    void win.loadURL("http://127.0.0.1:5173");
  } else {
    void win.loadFile(path.join(__dirname, "../renderer/index.html"));
  }
}

const gotLock = app.requestSingleInstanceLock();
if (!gotLock) {
  app.quit();
} else {
  app.on("second-instance", (_event, argv) => {
    const link = argv.find((arg) => arg.startsWith("ghostvpn://"));
    if (link) void joinLink(link);
    if (windowRef) {
      if (windowRef.isMinimized()) windowRef.restore();
      windowRef.focus();
    }
  });

  app.whenReady().then(() => {
    persisted = load();
    app.setAppUserModelId("family.ghost.vpn");
    void helloAvailable().then((value) => {
      hello = value;
      broadcast();
    });
    if (process.defaultApp) {
      app.setAsDefaultProtocolClient("ghostvpn", process.execPath, [path.resolve(process.argv[1] ?? "")]);
    } else {
      app.setAsDefaultProtocolClient("ghostvpn");
    }
    try {
      app.setLoginItemSettings({ openAtLogin: persisted.startOnBoot, args: ["--autostart"] });
    } catch {
      // Login items are a Windows concern. Other platforms can ignore this.
    }
    ipcMain.handle("state:get", () => snapshot());
    ipcMain.handle("tunnel:connect", () => connect());
    ipcMain.handle("tunnel:disconnect", () => disconnect());
    ipcMain.handle("profile:import", (_event, text: string) => importText(String(text ?? "")));
    ipcMain.handle("pref:kill", async (_event, enabled: boolean) => {
      await applyKillSwitch(Boolean(enabled));
      if (!persisted.killSwitch) persisted.ghostMode = false;
      save();
      broadcast();
      return snapshot();
    });
    ipcMain.handle("pref:boot", async (_event, enabled: boolean) => {
      persisted.startOnBoot = Boolean(enabled);
      try {
        app.setLoginItemSettings({ openAtLogin: persisted.startOnBoot, args: ["--autostart"] });
        if (persisted.profile && phase === "connected") {
          await tunnel.setServiceStart(persisted.startOnBoot ? "auto" : "demand");
        }
        message = null;
        save();
      } catch (error) {
        message = friendly(error);
      }
      broadcast();
      return snapshot();
    });
    ipcMain.handle("app:download-wireguard", () => shell.openExternal("https://www.wireguard.com/install/"));
    ipcMain.handle("cmd", (_event, name: string, payload?: Record<string, unknown>) => runCommand(name, payload ?? {}));
    createWindow();
    createTray();
    setInterval(() => {
      void refreshStatus();
    }, 2000);
    void startupJoin().then((handled) => { if (!handled) void maybeAutoConnect(); });
    void refreshMe();
    void pingServer();
    void refreshGeo();
    if (persisted.overlay) setOverlay(true);
    setInterval(checkSchedule, 30_000);
    setTimeout(checkSchedule, 4000);
    setInterval(() => {
      if (phase === "connected" && new Date().getHours() < 4 && !persisted.nightOwl) {
        persisted.nightOwl = true;
        checkAchievements();
      }
    }, 60_000);
    checkAchievements();
  });
}

/** First open after a friend's invite: the link we were launched with, else one the invite page copied. */
async function startupJoin(): Promise<boolean> {
  const link = process.argv.find((arg) => arg.startsWith("ghostvpn://"));
  if (link) {
    await joinLink(link);
    return true;
  }
  if (persisted.profile) return false;
  try {
    const text = clipboard.readText();
    if (text && looksLikeInvite(text)) {
      const result = await joinLink(text);
      return result.ok;
    }
  } catch {
    // No clipboard access: the Join box on Home still works.
  }
  return false;
}

async function maybeAutoConnect(): Promise<void> {
  // A device with no tunnel yet always sets itself up and connects on first open.
  const firstRun = !persisted.profile;
  if (!firstRun && !persisted.connectOnLaunch && !process.argv.includes("--autostart") && !persisted.wantOn) return;
  networkName = await currentNetwork();
  if (!firstRun && persisted.trustedActive && networkName && persisted.trustedNetworks.some((item) => item.toLowerCase() === networkName.toLowerCase())) {
    message = `Staying off on ${networkName}.`;
    broadcast();
    return;
  }
  await connect();
}

function currentNetwork(): Promise<string> {
  if (process.platform !== "win32") return Promise.resolve("");
  return new Promise((resolve) => {
    execFile("netsh", ["wlan", "show", "interfaces"], { windowsHide: true }, (error, stdout) => {
      if (error) {
        resolve("");
        return;
      }
      const match = stdout.match(/^\s*SSID\s*:\s*(.+)$/m);
      resolve(match?.[1]?.trim() && match[1].trim() !== "" ? match[1].trim() : "");
    });
  });
}

function brandFile(packagedName: string, sourceName: string): string {
  const packaged = path.join(process.resourcesPath, packagedName);
  if (fs.existsSync(packaged)) return packaged;
  return path.resolve(__dirname, "../../../../assets/brand", sourceName);
}

function trayIcon(): Electron.NativeImage {
  const factor = screen.getPrimaryDisplay().scaleFactor;
  const size = factor >= 2 ? 48 : factor >= 1.5 ? 32 : factor >= 1.25 ? 24 : 16;
  return nativeImage.createFromPath(brandFile(`icon-small-${size}.png`, `icon-small-${size}.png`));
}

let trayKey = "";

/** Tray menu: status line, Connect / Disconnect, ping overlay, open, quit. Rebuilt whenever state changes. */
function refreshTray(): void {
  if (!tray) return;
  const up = phase === "connected";
  const status = reconnecting
    ? "Reconnecting…"
    : up
      ? `Connected · ${BAKED.serverName}${pingMs !== null ? ` · ${pingMs} ms` : ""}`
      : phase === "connecting"
        ? "Connecting…"
        : phase === "disconnecting"
          ? "Disconnecting…"
          : "Not connected";
  const key = `${status}|${phase}|${Boolean(overlayWindow)}`;
  if (key === trayKey) return;
  trayKey = key;
  tray.setToolTip(`GhostVPN · ${status}`);
  tray.setContextMenu(
    Menu.buildFromTemplate([
      { label: status, enabled: false },
      { type: "separator" },
      { label: "Connect", enabled: !up && phase !== "connecting" && phase !== "disconnecting", click: () => void connect() },
      { label: "Disconnect", enabled: up || phase === "connecting" || reconnecting, click: () => void disconnect() },
      { type: "separator" },
      { label: "Ping overlay", type: "checkbox", checked: Boolean(overlayWindow), click: (item) => setOverlay(item.checked) },
      { label: "Open GhostVPN", click: () => { windowRef?.show(); windowRef?.focus(); } },
      { type: "separator" },
      { label: "Quit", click: () => app.quit() },
    ]),
  );
}

function createTray(): void {
  tray = new Tray(trayIcon());
  refreshTray();
  setInterval(refreshTray, 3000);
  tray.on("click", () => windowRef?.show());
}

// ----- 1.6: gaming ping overlay (always-on-top mini window) -----

function setOverlay(on: boolean): void {
  persisted.overlay = on;
  if (on && !overlayWindow) {
    const area = screen.getPrimaryDisplay().workArea;
    const win = new BrowserWindow({
      width: 196,
      height: 58,
      x: area.x + area.width - 216,
      y: area.y + 24,
      frame: false,
      transparent: true,
      resizable: false,
      skipTaskbar: true,
      alwaysOnTop: true,
      focusable: false,
      hasShadow: false,
      title: "GhostVPN ping",
      webPreferences: { preload: path.join(__dirname, "preload.js"), contextIsolation: true, nodeIntegration: false, sandbox: true },
    });
    win.setAlwaysOnTop(true, "screen-saver");
    win.setVisibleOnAllWorkspaces(true);
    if (process.env.GHOSTVPN_DEV === "1") void win.loadURL("http://127.0.0.1:5173/#overlay");
    else void win.loadFile(path.join(__dirname, "../renderer/index.html"), { hash: "overlay" });
    win.on("closed", () => {
      overlayWindow = null;
      persisted.overlay = false;
      save();
      broadcast();
    });
    overlayWindow = win;
    persisted.overlayUsed = true;
    checkAchievements();
  } else if (!on && overlayWindow) {
    overlayWindow.close();
    overlayWindow = null;
  }
  save();
  broadcast();
}

// ----- Scheduled VPN: on at start, off at end, acting only when the window changes -----

function checkSchedule(): void {
  const s = persisted.schedule;
  if (!s.on) {
    lastScheduleWant = null;
    return;
  }
  const now = new Date();
  const want = inWindow(s.start, s.end, now.getHours() * 60 + now.getMinutes());
  if (lastScheduleWant === null) {
    lastScheduleWant = want;
    if (want && phase !== "connected" && phase !== "connecting") void connect();
    return;
  }
  if (want === lastScheduleWant) return;
  lastScheduleWant = want;
  if (want && phase !== "connected") {
    notify("GhostVPN schedule", "Connecting as scheduled.");
    void connect();
  } else if (!want && phase === "connected") {
    notify("GhostVPN schedule", "Disconnecting as scheduled.");
    void disconnect();
  }
}

// ----- Live map: rough location from the public IP, only while the VPN is off -----

async function refreshGeo(): Promise<void> {
  if (phase === "connected" || phase === "connecting") return;
  for (const url of ["https://ipwho.is/", "https://ipapi.co/json/"]) {
    try {
      const response = await fetch(url, { headers: { "User-Agent": "GhostVPN" }, signal: AbortSignal.timeout(8000) });
      if (!response.ok) continue;
      const json = (await response.json()) as { latitude?: number; longitude?: number; city?: string };
      if (typeof json.latitude === "number" && typeof json.longitude === "number") {
        persisted.home = { lat: json.latitude, lon: json.longitude, city: String(json.city ?? "") };
        save();
        broadcast();
        return;
      }
    } catch {
      // Try the next service.
    }
  }
}

// ----- Achievements -----

function checkAchievements(): void {
  const keys = Object.keys(persisted.usageDaily).sort();
  const daily: Array<[string, number]> = [];
  for (let back = 29; back >= 0; back -= 1) {
    const key = dayKey(back);
    daily.push([key, persisted.usageDaily[key] ?? 0]);
  }
  const progress = {
    connects: persisted.connects,
    totalBytes: keys.reduce((sum, key) => sum + (persisted.usageDaily[key] ?? 0), 0),
    adsBlocked: blockedTotal,
    streakDays: streak(daily),
    speedTests: persisted.speedTests,
    invites: persisted.invites,
    nightOwl: persisted.nightOwl,
    overlay: persisted.overlayUsed,
    scheduled: persisted.schedule.on,
    family: persisted.filters.family || persisted.filters.safeSearch,
    themed: persisted.theme !== "violet",
    boosted: persisted.speedBoost,
  };
  const now = unlocked(progress);
  const fresh = now.filter((id) => !persisted.achievements.includes(id));
  if (!fresh.length) return;
  persisted.achievements = [...persisted.achievements, ...fresh];
  save();
  const first = ACHIEVEMENTS.find((a) => a.id === fresh[0]);
  if (first) notify("Achievement unlocked", `${first.emoji} ${first.title}`);
  broadcast();
}

// ----- Backup and restore -----

const NOT_BACKED_UP = new Set(["adminToken", "profile", "lockSalt", "lockHash", "wantOn"]);

async function exportBackup(includeKey: boolean): Promise<string | null> {
  const target = await dialog.showSaveDialog(windowRef ?? undefined!, {
    title: "Save GhostVPN backup",
    defaultPath: path.join(app.getPath("documents"), "ghostvpn-backup.json"),
    filters: [{ name: "GhostVPN backup", extensions: ["json"] }],
  });
  if (target.canceled || !target.filePath) return null;
  const settings: Record<string, unknown> = {};
  for (const [key, value] of Object.entries(persisted)) if (!NOT_BACKED_UP.has(key)) settings[key] = value;
  const out: Record<string, unknown> = { app: "GhostVPN", format: 1, platform: "windows", exportedAt: Date.now(), settings };
  if (includeKey && persisted.profile) {
    out.tunnel = persisted.profile.configText;
    out.serverName = persisted.profile.name;
    const keys = path.join(app.getPath("userData"), "device-keys.json");
    if (fs.existsSync(keys)) out.deviceKeys = JSON.parse(fs.readFileSync(keys, "utf8"));
  }
  fs.writeFileSync(target.filePath, JSON.stringify(out, null, 2), { mode: 0o600 });
  return target.filePath;
}

async function importBackup(): Promise<boolean> {
  const picked = await dialog.showOpenDialog(windowRef ?? undefined!, { title: "Restore GhostVPN backup", properties: ["openFile"], filters: [{ name: "GhostVPN backup", extensions: ["json"] }] });
  if (picked.canceled || !picked.filePaths[0]) return false;
  const json = JSON.parse(fs.readFileSync(picked.filePaths[0], "utf8")) as Record<string, unknown>;
  if (json.app !== "GhostVPN") throw new InviteError("That isn't a GhostVPN backup.");
  const settings = (json.settings ?? {}) as Record<string, unknown>;
  const allowed = new Set(Object.keys(defaults));
  for (const [key, value] of Object.entries(settings)) {
    if (allowed.has(key) && !NOT_BACKED_UP.has(key) && value !== null && typeof value === typeof (defaults as Record<string, unknown>)[key]) {
      (persisted as Record<string, unknown>)[key] = value;
    }
  }
  const tunnelText = typeof json.tunnel === "string" ? json.tunnel : "";
  if (tunnelText.includes("[Interface]") && tunnelText.includes("PrivateKey")) {
    const parsed = parseWgConfig(tunnelText);
    if (parsed.valid) {
      persisted.profile = { id: "ghostvpn", name: String(json.serverName || BAKED.serverName), endpoint: parsed.endpoint, gateway: parsed.gateway, fullTunnel: parsed.fullTunnel, configText: tunnelText };
      if (json.deviceKeys) fs.writeFileSync(path.join(app.getPath("userData"), "device-keys.json"), JSON.stringify(json.deviceKeys), { mode: 0o600 });
    }
  }
  save();
  await applyPreferences();
  if (persisted.overlay !== Boolean(overlayWindow)) setOverlay(persisted.overlay);
  lastScheduleWant = null;
  void refreshMe();
  broadcast();
  return true;
}

async function runCommand(name: string, payload: Record<string, unknown>): Promise<unknown> {
  if (name === "ghost") {
    // Ghost Mode = ad and tracker blocking + kill switch together.
    const enabled = Boolean(payload.enabled);
    persisted.ghostMode = enabled;
    if (enabled) persisted.adBlock = true;
    await applyKillSwitch(enabled);
    await applyPreferences();
    save();
    broadcast();
    return snapshot();
  }
  if (name === "adblock") {
    persisted.adBlock = Boolean(payload.enabled);
    if (!persisted.adBlock) persisted.ghostMode = false;
    await applyPreferences();
    save();
    broadcast();
    return snapshot();
  }
  if (name === "launch") {
    persisted.connectOnLaunch = Boolean(payload.enabled);
    save();
    broadcast();
    return snapshot();
  }
  if (name === "gaming") {
    persisted.gamingMode = Boolean(payload.enabled);
    await applyPreferences();
    save();
    broadcast();
    return snapshot();
  }
  if (name === "accent") {
    const accent = String(payload.accent || "mint");
    if (accent === "mint" || accent === "violet" || accent === "cyan") persisted.accent = accent;
    save();
    broadcast();
    return snapshot();
  }
  if (name === "trust") {
    networkName = await currentNetwork();
    const nameOfNetwork = String(payload.name || networkName);
    if (nameOfNetwork && !persisted.trustedNetworks.includes(nameOfNetwork)) persisted.trustedNetworks.push(nameOfNetwork);
    if (persisted.trustedNetworks.length) persisted.trustedActive = true;
    save();
    broadcast();
    return snapshot();
  }
  if (name === "untrust") {
    persisted.trustedNetworks = persisted.trustedNetworks.filter((item) => item !== String(payload.name));
    save();
    broadcast();
    return snapshot();
  }
  if (name === "alert") {
    persisted.dataAlertGb = Number(payload.gb) || 0;
    persisted.alerted = false;
    save();
    broadcast();
    return snapshot();
  }
  if (name === "admin") {
    persisted.adminToken = String(payload.token || "");
    save();
    broadcast();
    return snapshot();
  }
  const local = await localCommand(name, payload);
  if (local !== undefined) return local;
  if (!serverReady()) throw new InviteError("This build is waiting for the London server.");
  if (name === "stats") {
    return requestPinned(invite(), os.hostname(), { path: "/v1/stats", method: "GET" });
  }
  if (name === "me") return refreshMe();
  if (name === "saveProfile") {
    await refreshMe({ displayName: String(payload.displayName || "").slice(0, 32), avatar: String(payload.avatar || "ghost") });
    return snapshot();
  }
  if (name === "peers") {
    if (!me && persisted.profile) await refreshMe();
    return adminRequest("/v1/admin/peers", "GET");
  }
  if (name === "inviteCreate") {
    const label = String(payload.label || "friend").slice(0, 20);
    return adminRequest("/v1/admin/invites", "POST", { label, maxUses: 1, expiresInDays: 7 });
  }
  if (name === "inviteList") return adminRequest("/v1/admin/invites", "GET");
  if (name === "inviteRevoke") {
    const prefix = String(payload.prefix || "").replace(/[^A-Za-z0-9]/g, "").slice(0, 4);
    if (prefix.length !== 4) throw new InviteError("That invite can't be revoked.");
    return adminRequest(`/v1/admin/invites/${prefix}`, "DELETE");
  }
  if (name === "joinInvite") return joinLink(String(payload.text || ""));
  if (name === "clipboardText") {
    try {
      return clipboard.readText();
    } catch {
      return "";
    }
  }
  if (name === "kick" || name === "block") {
    const id = String(payload.id || "").replace(/[^A-Za-z0-9_-]/g, "");
    return adminRequest(`/v1/admin/peers/${id}/${name}`, "POST", {});
  }
  if (name === "peerAction") {
    const id = String(payload.id || "").replace(/[^0-9]/g, "");
    const action = String(payload.action || "");
    if (!["disconnect", "resume", "ban", "unban"].includes(action)) throw new InviteError("Unknown action.");
    return adminRequest(`/v1/admin/peers/${id}/${action}`, "POST", {});
  }
  if (name === "filters") {
    const config = persisted.profile?.configText;
    if (!config) throw new InviteError("Connect once first.");
    const body = {
      family: Boolean(payload.family),
      safeSearch: Boolean(payload.safeSearch),
      malware: Boolean(payload.malware),
      adblock: persisted.adBlock || persisted.ghostMode,
    };
    const reply = await requestPinned(invite(), os.hostname(), { path: "/v1/me/filters", method: "POST", json: body, headers: deviceHeaders(config, "POST", "/v1/me/filters") });
    const f = (reply.filters ?? body) as Record<string, unknown>;
    persisted.filters = { family: Boolean(f.family), safeSearch: Boolean(f.safeSearch), malware: Boolean(f.malware) };
    if (persisted.filters.family || persisted.filters.safeSearch) persisted.dnsMode = "ghost";
    await applyPreferences();
    save();
    checkAchievements();
    broadcast();
    return snapshot();
  }
  if (name === "editPeer") {
    const id = String(payload.id || "").replace(/[^A-Za-z0-9_-]/g, "");
    const body: Record<string, unknown> = {};
    for (const key of ["displayName", "avatar", "capGb", "admin"]) if (payload[key] !== undefined) body[key] = payload[key];
    const reply = await adminRequest(`/v1/admin/peers/${id}/profile`, "POST", body);
    if (me && id === me.clientId) await refreshMe();
    return reply;
  }
  if (name === "leak") {
    return runLeak();
  }
  if (name === "speed") {
    const result = await speedTest();
    persisted.speedTests += 1;
    save();
    checkAchievements();
    return result;
  }
  return snapshot();
}

/** Commands that don't need the server. Returns undefined when it isn't one of them. */
async function localCommand(name: string, payload: Record<string, unknown>): Promise<unknown> {
  if (name === "linkCheck") return checkLink(String(payload.url || ""));
  if (name === "openChecked") {
    const url = String(payload.url || "");
    const verdict = await checkLink(url);
    if (verdict.risk === "danger") return verdict;
    if (verdict.url.startsWith("http://") || verdict.url.startsWith("https://")) await shell.openExternal(verdict.url);
    return verdict;
  }
  if (name === "pwnedPassword") return passwordCount(String(payload.password || ""));
  if (name === "breachEmail") return emailBreaches(String(payload.email || ""));
  if (name === "wifiInfo") return wifiInfo();
  if (name === "boostOn") {
    const result = await boostOn();
    if (!persisted.gamingMode) {
      persisted.gamingMode = true;
      await applyPreferences();
      save();
    }
    setOverlay(true);
    broadcast();
    return result;
  }
  if (name === "boostOff") {
    const result = await boostOff();
    broadcast();
    return result;
  }
  if (name === "boostStatus") return boostStatus();
  if (name === "theme") {
    const theme = String(payload.theme || "violet");
    if (theme === "violet" || theme === "ember" || theme === "ice") persisted.theme = theme;
    save();
    checkAchievements();
    broadcast();
    return snapshot();
  }
  if (name === "dns") {
    const mode = String(payload.mode || "ghost") as DnsMode;
    if (!["ghost", "cloudflare", "quad9", "google", "custom"].includes(mode)) throw new InviteError("Unknown DNS option.");
    persisted.dnsMode = mode;
    persisted.customDns = String(payload.custom ?? persisted.customDns).slice(0, 64);
    await applyPreferences();
    save();
    broadcast();
    return snapshot();
  }
  if (name === "boost") {
    persisted.speedBoost = Boolean(payload.enabled);
    await applyPreferences();
    save();
    checkAchievements();
    broadcast();
    return snapshot();
  }
  if (name === "schedule") {
    const clamp = (v: unknown, d: number): number => ((Math.round(Number(v ?? d)) % 1440) + 1440) % 1440;
    persisted.schedule = { on: Boolean(payload.on), start: clamp(payload.start, persisted.schedule.start), end: clamp(payload.end, persisted.schedule.end) };
    lastScheduleWant = null;
    save();
    checkSchedule();
    checkAchievements();
    broadcast();
    return snapshot();
  }
  if (name === "overlay") {
    setOverlay(Boolean(payload.enabled));
    return snapshot();
  }
  if (name === "open") {
    const url = String(payload.url || "");
    if (GHOST_APP_URLS.includes(url)) await shell.openExternal(url);
    return snapshot();
  }
  if (name === "invited") {
    persisted.invites += 1;
    save();
    checkAchievements();
    return snapshot();
  }
  if (name === "backupSave") {
    const file = await exportBackup(Boolean(payload.includeKey));
    return { saved: file };
  }
  if (name === "backupLoad") {
    const ok = await importBackup();
    return { restored: ok, state: snapshot() };
  }
  if (name === "blocked") {
    blockedTotal = Math.max(blockedTotal, Number(payload.total) || 0);
    checkAchievements();
    return snapshot();
  }
  if (name === "dropAlerts") {
    persisted.dropAlerts = Boolean(payload.enabled);
    save();
    broadcast();
    return snapshot();
  }
  if (name === "tour") {
    persisted.tourDone = true;
    save();
    broadcast();
    return snapshot();
  }
  if (name === "split") {
    const items = (Array.isArray(payload.excludes) ? payload.excludes : [])
      .map((item) => String(item).trim().toLowerCase())
      .filter((item) => /^(\d+\.\d+\.\d+\.\d+(\/\d{1,2})?|[a-z0-9.-]+\.[a-z]{2,})$/.test(item))
      .slice(0, 64);
    persisted.splitExcludes = [...new Set(items)];
    persisted.resolvedExcludes = await resolveExcludes(persisted.splitExcludes);
    save();
    if (phase === "connected") {
      try {
        await tunnel.connect(confPath());
      } catch (error) {
        message = friendly(error);
      }
    }
    broadcast();
    return snapshot();
  }
  if (name === "lockSet") {
    const pin = String(payload.pin || "");
    if (!/^\d{4,8}$/.test(pin)) throw new InviteError("Use a 4 to 8 digit PIN.");
    const { salt, hash } = hashPin(pin);
    persisted.lockSalt = salt;
    persisted.lockHash = hash;
    unlockedSession = true;
    save();
    broadcast();
    return snapshot();
  }
  if (name === "lockClear") {
    if (persisted.lockHash && !unlockedSession) throw new InviteError("Unlock first.");
    persisted.lockSalt = "";
    persisted.lockHash = "";
    save();
    broadcast();
    return snapshot();
  }
  if (name === "unlock") {
    if (!checkPin(String(payload.pin || ""), persisted.lockSalt, persisted.lockHash)) throw new InviteError("That PIN isn't right.");
    unlockedSession = true;
    broadcast();
    return snapshot();
  }
  if (name === "hello") {
    if (!(await helloVerify())) throw new InviteError("Windows Hello didn't verify you.");
    unlockedSession = true;
    broadcast();
    return snapshot();
  }
  if (name === "relock") {
    unlockedSession = false;
    broadcast();
    return snapshot();
  }
  if (name === "pingServers") {
    await pingServer();
    return snapshot();
  }
  if (name === "selectServer") {
    persisted.serverId = "london";
    save();
    return snapshot();
  }
  if (name === "updateCheck") {
    update = { ...update, checking: true, error: null };
    broadcast();
    try {
      const latest = await latestRelease();
      const isNewer = Boolean(latest && newer(latest.version, app.getVersion()));
      update = { checking: false, latest: isNewer ? latest!.version : null, url: isNewer ? latest!.url : null, upToDate: !isNewer, progress: null, error: null };
    } catch {
      update = { ...update, checking: false, error: "Couldn't reach GitHub to check for updates." };
    }
    broadcast();
    return snapshot();
  }
  if (name === "updateInstall") {
    const url = update.url;
    if (!url) return snapshot();
    update = { ...update, progress: 0, error: null };
    broadcast();
    try {
      let last = 0;
      const file = await download(url, (fraction) => {
        update = { ...update, progress: fraction };
        if (fraction - last > 0.02) {
          last = fraction;
          broadcast();
        }
      });
      update = { ...update, progress: 1 };
      broadcast();
      runInstaller(file);
      setTimeout(() => app.quit(), 800);
    } catch (error) {
      update = { ...update, progress: null, error: friendly(error) };
      broadcast();
    }
    return snapshot();
  }
  return undefined;
}

app.on("window-all-closed", () => {
  if (process.platform !== "darwin") app.quit();
});
