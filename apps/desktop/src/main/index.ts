import { app, BrowserWindow, ipcMain, shell } from "electron";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import { inviteFromText, InviteError, requestPinned } from "./invite";
import { createTunnel, TunnelError, type TunnelDriver } from "./tunnel";
import type { AppState, ImportResult, ProfileSummary, TunnelPhase } from "../shared/types";
import { parseWgConfig } from "../shared/wg";

type Profile = ProfileSummary & { configText: string };

type Persisted = {
  profile: Profile | null;
  killSwitch: boolean;
  startOnBoot: boolean;
};

const tunnel: TunnelDriver = createTunnel();
let phase: TunnelPhase = "idle";
let pingMs: number | null = null;
let rxBytes: number | null = null;
let txBytes: number | null = null;
let message: string | null = null;
let windowRef: BrowserWindow | null = null;

function storePath(): string {
  return path.join(app.getPath("userData"), "ghostvpn-state.json");
}

function confPath(): string {
  return path.join(app.getPath("userData"), "ghostvpn.conf");
}

function load(): Persisted {
  try {
    const parsed = JSON.parse(fs.readFileSync(storePath(), "utf8")) as Persisted;
    return {
      profile: parsed.profile ?? null,
      killSwitch: Boolean(parsed.killSwitch),
      startOnBoot: Boolean(parsed.startOnBoot),
    };
  } catch {
    return { profile: null, killSwitch: false, startOnBoot: false };
  }
}

let persisted: Persisted = { profile: null, killSwitch: false, startOnBoot: false };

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
  if (!persisted.profile || phase === "connecting") return;
  const status = await tunnel.status();
  if (status.running) {
    phase = "connected";
    rxBytes = status.rx;
    txBytes = status.tx;
    pingMs = await tunnel.ping(persisted.profile.gateway);
  } else if (phase === "connected") {
    phase = "idle";
    pingMs = null;
  }
  broadcast();
}

async function connect(): Promise<AppState> {
  if (!persisted.profile) {
    message = "Add a tunnel first. You'll need an invite from whoever runs the server.";
    phase = "error";
    broadcast();
    return snapshot();
  }
  phase = "connecting";
  message = null;
  broadcast();
  try {
    save();
    await tunnel.connect(confPath());
    if (persisted.startOnBoot) await tunnel.setServiceStart("auto");
    phase = "connected";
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
  try {
    await tunnel.disconnect(persisted.startOnBoot);
    phase = "idle";
    pingMs = null;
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
    backgroundColor: "#08090d",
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
      const next = Boolean(enabled);
      try {
        if (persisted.profile) {
          await tunnel.setKillSwitch(next, endpointHost(persisted.profile.endpoint), endpointPort(persisted.profile.endpoint));
        }
        persisted.killSwitch = next;
        message = null;
        save();
      } catch (error) {
        message = friendly(error);
        phase = "error";
      }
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
    createWindow();
    setInterval(() => {
      void refreshStatus();
    }, 3000);
    if (process.argv.includes("--autostart") && persisted.startOnBoot && persisted.profile) {
      void connect();
    }
  });
}

app.on("window-all-closed", () => {
  if (process.platform !== "darwin") app.quit();
});
