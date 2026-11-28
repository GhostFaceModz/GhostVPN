import { spawn } from "node:child_process";
import fs from "node:fs";
import path from "node:path";

export type TunnelStatus = {
  running: boolean;
  rx: number | null;
  tx: number | null;
  /** Unix seconds of the latest WireGuard handshake, when known. */
  handshake?: number | null;
};

export interface TunnelDriver {
  readonly mock: boolean;
  wireguardInstalled(): boolean;
  connect(confPath: string): Promise<void>;
  disconnect(keepInstalled: boolean): Promise<void>;
  status(): Promise<TunnelStatus>;
  ping(host: string): Promise<number | null>;
  setServiceStart(mode: "auto" | "demand"): Promise<void>;
  setKillSwitch(enabled: boolean, endpointHost: string, endpointPort: number): Promise<void>;
}

export class TunnelError extends Error {
  constructor(
    message: string,
    readonly code: "WIREGUARD_MISSING" | "ELEVATION" | "TUNNEL" = "TUNNEL",
  ) {
    super(message);
    this.name = "TunnelError";
  }
}

const TUNNEL = "ghostvpn";
const SERVICE = `WireGuardTunnel$${TUNNEL}`;

export function findWireGuard(): { exe: string; wg: string } | null {
  // The installer ships WireGuard's own signed wireguard.exe and wg.exe next to the
  // app, so nothing else needs installing. A system-wide install is only a fallback.
  const bundled = [
    process.resourcesPath ? path.join(process.resourcesPath, "wireguard", "wireguard.exe") : "",
    path.resolve(__dirname, "../../resources/wireguard/wireguard.exe"),
  ];
  const candidates = [
    process.env.GHOSTVPN_WIREGUARD,
    ...bundled,
    "C:\\Program Files\\WireGuard\\wireguard.exe",
    "C:\\Program Files (x86)\\WireGuard\\wireguard.exe",
  ].filter((value): value is string => Boolean(value));
  for (const exe of candidates) {
    if (fs.existsSync(exe)) {
      const wg = path.join(path.dirname(exe), "wg.exe");
      return { exe, wg };
    }
  }
  return null;
}

function run(file: string, args: string[], timeoutMs = 60000): Promise<{ code: number; stdout: string; stderr: string }> {
  return new Promise((resolve) => {
    const child = spawn(file, args, { windowsHide: true });
    let stdout = "";
    let stderr = "";
    const timer = setTimeout(() => {
      child.kill();
      resolve({ code: 124, stdout, stderr: stderr || "timed out" });
    }, timeoutMs);
    child.stdout?.on("data", (chunk: Buffer) => {
      stdout += chunk.toString("utf8");
    });
    child.stderr?.on("data", (chunk: Buffer) => {
      stderr += chunk.toString("utf8");
    });
    child.on("error", (error) => {
      clearTimeout(timer);
      resolve({ code: 127, stdout, stderr: error.message });
    });
    child.on("close", (code) => {
      clearTimeout(timer);
      resolve({ code: code ?? 1, stdout, stderr });
    });
  });
}

export class WindowsTunnel implements TunnelDriver {
  readonly mock = false;
  private readonly tools = findWireGuard();

  wireguardInstalled(): boolean {
    return this.tools !== null;
  }

  async connect(confPath: string): Promise<void> {
    if (!this.tools) {
      throw new TunnelError(
        "GhostVPN's tunnel files are missing from this install. Reinstall GhostVPN.",
        "WIREGUARD_MISSING",
      );
    }
    const query = await run("sc", ["query", SERVICE], 8000);
    if (!/RUNNING|STOPPED|START_PENDING|STOP_PENDING/.test(query.stdout)) {
      const installed = await run(this.tools.exe, ["/installtunnelservice", confPath]);
      if (installed.code !== 0) {
        throw new TunnelError(installed.stderr || installed.stdout || "WireGuard didn't install the tunnel.", "ELEVATION");
      }
    } else {
      await run(this.tools.exe, ["/uninstalltunnelservice", TUNNEL], 20000);
      const installed = await run(this.tools.exe, ["/installtunnelservice", confPath]);
      if (installed.code !== 0) {
        throw new TunnelError(installed.stderr || "WireGuard didn't start the tunnel.", "ELEVATION");
      }
    }
    const ready = await this.waitUntilRunning();
    if (!ready) throw new TunnelError("The WireGuard tunnel service didn't reach a running state.");
  }

  async disconnect(keepInstalled: boolean): Promise<void> {
    if (!this.tools) return;
    if (keepInstalled) {
      await run("sc", ["stop", SERVICE], 20000);
      return;
    }
    await run(this.tools.exe, ["/uninstalltunnelservice", TUNNEL], 20000);
  }

  async status(): Promise<TunnelStatus> {
    const query = await run("sc", ["query", SERVICE], 8000);
    const running = /STATE\s+:\s+\d+\s+RUNNING/.test(query.stdout);
    if (!running || !this.tools) return { running, rx: null, tx: null };
    const dump = await run(this.tools.wg, ["show", TUNNEL, "dump"], 8000);
    if (dump.code !== 0) return { running, rx: null, tx: null };
    let rx = 0;
    let tx = 0;
    let sawPeer = false;
    let handshake = 0;
    for (const line of dump.stdout.split(/\r?\n/)) {
      const parts = line.trim().split("\t");
      if (parts.length < 8) continue;
      sawPeer = true;
      handshake = Math.max(handshake, Number(parts[4]) || 0);
      rx += Number(parts[5]) || 0;
      tx += Number(parts[6]) || 0;
    }
    return { running, rx: sawPeer ? rx : null, tx: sawPeer ? tx : null, handshake: handshake || null };
  }

  async ping(host: string): Promise<number | null> {
    if (!host) return null;
    const result = await run("ping", ["-n", "1", "-w", "1000", host], 4000);
    const match = result.stdout.match(/time[=<](\d+)/i);
    return match ? Number(match[1]) : null;
  }

  async setServiceStart(mode: "auto" | "demand"): Promise<void> {
    await run("sc", ["config", SERVICE, "start=", mode], 8000);
  }

  async setKillSwitch(enabled: boolean, endpointHost: string, endpointPort: number): Promise<void> {
    const script = firewallScript();
    const exe = this.tools?.exe ?? "C:\\Program Files\\WireGuard\\wireguard.exe";
    const inner = enabled
      ? `& '${psQuote(script)}' -Enable -EndpointHost '${psQuote(endpointHost)}' -EndpointPort ${endpointPort} -TunnelAlias '${TUNNEL}' -WireGuardExe '${psQuote(exe)}'`
      : `& '${psQuote(script)}' -Disable`;
    const encoded = Buffer.from(inner, "utf16le").toString("base64");
    const result = await run(
      "powershell.exe",
      [
        "-NoProfile",
        "-Command",
        `$p = Start-Process -FilePath powershell.exe -Verb RunAs -Wait -PassThru -ArgumentList '-NoProfile','-ExecutionPolicy','Bypass','-EncodedCommand','${encoded}'; if ($null -eq $p) { exit 1 }; exit $p.ExitCode`,
      ],
      120000,
    );
    if (result.code !== 0) {
      throw new TunnelError("Windows asked for permission and didn't get it, so the kill switch stayed as it was.", "ELEVATION");
    }
  }

  private async waitUntilRunning(): Promise<boolean> {
    for (let attempt = 0; attempt < 15; attempt += 1) {
      const query = await run("sc", ["query", SERVICE], 8000);
      if (/STATE\s+:\s+\d+\s+RUNNING/.test(query.stdout)) return true;
      await new Promise((resolve) => setTimeout(resolve, 400));
    }
    return false;
  }
}

export class MockTunnel implements TunnelDriver {
  readonly mock = true;
  private running = false;
  private bytes = 0;
  private started = 0;

  wireguardInstalled(): boolean {
    return true;
  }

  async connect(_confPath: string): Promise<void> {
    await new Promise((resolve) => setTimeout(resolve, 900));
    this.running = true;
    this.started = Date.now();
  }

  async disconnect(_keepInstalled: boolean): Promise<void> {
    this.running = false;
  }

  async status(): Promise<TunnelStatus> {
    if (!this.running) return { running: false, rx: 0, tx: 0 };
    const elapsed = (Date.now() - this.started) / 1000;
    this.bytes = Math.floor(elapsed * 120000);
    return { running: true, rx: this.bytes, tx: Math.floor(this.bytes / 6), handshake: Math.floor(Date.now() / 1000) - 5 };
  }

  async ping(host: string): Promise<number | null> {
    if (!this.running || !host) return null;
    return 18;
  }

  async setServiceStart(_mode: "auto" | "demand"): Promise<void> {}

  async setKillSwitch(_enabled: boolean, _endpointHost: string, _endpointPort: number): Promise<void> {}
}

function firewallScript(): string {
  if (process.env.GHOSTVPN_FIREWALL_SCRIPT && fs.existsSync(process.env.GHOSTVPN_FIREWALL_SCRIPT)) {
    return process.env.GHOSTVPN_FIREWALL_SCRIPT;
  }
  const packaged = path.join(process.resourcesPath, "firewall.ps1");
  if (fs.existsSync(packaged)) return packaged;
  return path.resolve(__dirname, "../../resources/firewall.ps1");
}

function psQuote(value: string): string {
  return value.replace(/'/g, "''");
}

export function createTunnel(): TunnelDriver {
  if (process.env.GHOSTVPN_MOCK === "1" || process.platform !== "win32") return new MockTunnel();
  return new WindowsTunnel();
}
