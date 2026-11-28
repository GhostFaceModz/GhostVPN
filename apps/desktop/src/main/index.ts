import { app, BrowserWindow, ipcMain, Menu, nativeImage, screen, shell, Tray } from "electron";
import { execFile } from "node:child_process";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { BAKED, serverReady } from "../shared/baked";
import type { AppState, ImportResult, ProfileSummary, TunnelPhase } from "../shared/types";
import { parseWgConfig } from "../shared/wg";
import { inviteFromText, InviteError, requestPinned } from "./invite";
import dns from "node:dns";
import { buildInterfaceConfig, enrollDevice, loadOrCreateKeys, publicIp, speedTest } from "./session";
import { createTunnel, TunnelError, type TunnelDriver } from "./tunnel";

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
  adminToken: string;
  dataAlertGb: number;
  monthKey: string;
  monthBytes: number;
  alerted: boolean;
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
  adminToken: "",
  dataAlertGb: 50,
  monthKey: "",
  monthBytes: 0,
  alerted: false,
};

function storePath(): string {
  return path.join(app.getPath("userData"), "ghostvpn-state.json");
}

function confPath(): string {
  return path.join(app.getPath("userData"), "ghostvpn.conf");
}

function load(): Persisted {
  try {
    const parsed = JSON.parse(fs.readFileSync(storePath(), "utf8")) as Persisted;
    return { ...defaults, ...parsed, profile: parsed.profile ?? null, trustedNetworks: parsed.trustedNetworks ?? [] };
  } catch {
    return { ...defaults };
  }
}

let persisted: Persisted = { ...defaults };

function save(): void {
  fs.mkdirSync(path.dirname(storePath()), { recursive: true });
  fs.writeFileSync(storePath(), JSON.stringify(persisted, null, 2), { mode: 0o600 });
  if (persisted.profile) {
    fs.writeFileSync(confPath(), persisted.profile.configText.replace(/\r\n/g, "\n"), { mode: 0o600 });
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
    trustedNetworks: persisted.trustedNetworks,
    adminUnlocked: Boolean(persisted.adminToken),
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
  };
}

function broadcast(): void {
  windowRef?.webContents.send("state", snapshot());
}

function friendly(error: unknown): string {
  if (error instanceof TunnelError || error instanceof InviteError) return error.message;
  if (error instanceof Error && error.message) return error.message;
  return "Something went wrong with the tunnel.";
}

async function refreshStatus(): Promise<void> {
  if (!persisted.profile || phase === "connecting" || phase === "disconnecting") return;
  const status = await tunnel.status();
  if (status.running) {
    phase = "connected";
    rxBytes = status.rx;
    txBytes = status.tx;
    if (tick++ % 3 === 0 || pingMs === null) pingMs = await tunnel.ping(persisted.profile.gateway);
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
    if (lastTransfer.seen) persisted.monthBytes += delta;
    lastTransfer = { rx, tx, seen: true };
    if (persisted.dataAlertGb > 0 && persisted.monthBytes > persisted.dataAlertGb * 1_000_000_000 && !persisted.alerted) {
      persisted.alerted = true;
      message = `Monthly data passed ${persisted.dataAlertGb} GB.`;
    }
  } else if (phase === "connected") {
    phase = "idle";
    pingMs = null;
    resetRates();
  }
  broadcast();
}

/** Rewrites DNS and MTU in the saved config after a settings change, and reconnects if the tunnel is up. */
async function applyPreferences(): Promise<void> {
  const profile = persisted.profile;
  if (!profile) return;
  const dnsLine = persisted.adBlock ? `DNS = ${profile.gateway || "10.8.0.1"}` : "DNS = 1.1.1.1";
  const mtuLine = `MTU = ${persisted.gamingMode ? 1280 : 1420}`;
  let text = profile.configText;
  text = /^DNS\s*=.*$/m.test(text) ? text.replace(/^DNS\s*=.*$/m, dnsLine) : text.replace(/^(Address\s*=.*)$/m, `$1\n${dnsLine}`);
  text = /^MTU\s*=.*$/m.test(text) ? text.replace(/^MTU\s*=.*$/m, mtuLine) : text.replace(/^(Address\s*=.*)$/m, `$1\n${mtuLine}`);
  if (text === profile.configText) return;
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
}

async function connect(): Promise<AppState> {
  if (phase === "connecting") return snapshot();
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
    save();
    await tunnel.connect(confPath());
    if (persisted.startOnBoot) await tunnel.setServiceStart("auto");
    phase = "connected";
    if (persisted.profile) persisted.profile.connectedAt = Date.now();
    save();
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
  if (phase === "connecting" || phase === "disconnecting") return snapshot();
  phase = "disconnecting";
  broadcast();
  try {
    await tunnel.disconnect(persisted.startOnBoot);
    phase = "idle";
    pingMs = null;
    resetRates();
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
    if (/ghostvpn:\/\/import/i.test(trimmed)) {
      const invite = inviteFromText(trimmed);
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
    if (link) windowRef?.webContents.send("invite", link);
    if (windowRef) {
      if (windowRef.isMinimized()) windowRef.restore();
      windowRef.focus();
    }
  });

  app.whenReady().then(() => {
    persisted = load();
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
    void maybeAutoConnect();
  });
}

async function maybeAutoConnect(): Promise<void> {
  if (!persisted.connectOnLaunch && !process.argv.includes("--autostart")) return;
  networkName = await currentNetwork();
  if (networkName && persisted.trustedNetworks.some((item) => item.toLowerCase() === networkName.toLowerCase())) {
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

function createTray(): void {
  tray = new Tray(trayIcon());
  const refresh = (): void => {
    tray?.setToolTip(phase === "connected" ? "GhostVPN · connected" : "GhostVPN");
    tray?.setContextMenu(
      Menu.buildFromTemplate([
        { label: phase === "connected" ? "Disconnect" : "Connect", click: () => void (phase === "connected" ? disconnect() : connect()) },
        { label: "Open GhostVPN", click: () => windowRef?.show() },
        { type: "separator" },
        { label: "Quit", click: () => app.quit() },
      ]),
    );
  };
  refresh();
  setInterval(refresh, 3000);
  tray.on("click", () => windowRef?.show());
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
  if (!serverReady()) throw new InviteError("This build is waiting for the London server.");
  const invite = { host: BAKED.host, port: BAKED.port, code: BAKED.groupCode, pin: BAKED.certPin };
  if (name === "stats") {
    return requestPinned(invite, os.hostname(), { path: "/v1/stats", method: "GET" });
  }
  if (name === "peers") {
    if (!persisted.adminToken) throw new InviteError("Unlock admin with your admin token first.");
    return requestPinned(invite, os.hostname(), { path: "/v1/admin/peers", method: "GET", token: persisted.adminToken });
  }
  if (name === "kick" || name === "block") {
    if (!persisted.adminToken) throw new InviteError("Unlock admin with your admin token first.");
    const id = String(payload.id || "").replace(/[^A-Za-z0-9_-]/g, "");
    return requestPinned(invite, os.hostname(), {
      path: `/v1/admin/peers/${id}/${name}`,
      json: {},
      token: persisted.adminToken,
    });
  }
  if (name === "leak") {
    const ip = await publicIp().catch(() => "");
    const adResolves = await new Promise<string>((resolve) => {
      dns.lookup("doubleclick.net", { family: 4 }, (error, address) => resolve(error ? "" : address));
    });
    return {
      ip,
      ipHidden: ip !== "" && ip === BAKED.host,
      dnsHidden: phase === "connected" && persisted.adBlock && (adResolves === "0.0.0.0" || adResolves === ""),
    };
  }
  if (name === "speed") {
    return speedTest();
  }
  return snapshot();
}

app.on("window-all-closed", () => {
  if (process.platform !== "darwin") app.quit();
});
