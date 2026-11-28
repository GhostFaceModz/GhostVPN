import { useEffect, useRef, useState, type ReactElement, type ReactNode } from "react";
import QRCode from "qrcode";
import appIconUrl from "../../../../assets/brand/app-icon-1024.png";
import connectedUrl from "../../../../assets/brand/ghost-connected.png";
import disconnectedUrl from "../../../../assets/brand/ghost-disconnected.png";
import type { AppState, PeerRow, ServerStats } from "../shared/types";
import { formatBytes } from "../shared/wg";
import { Orb } from "./Orb";
import { previewFor, previewPeers, previewStats } from "./preview";

type Screen = "home" | "invite" | "admin" | "settings";

export const DOWNLOAD_LINK = "https://github.com/GhostFaceModz/GhostVPN/releases/latest";

type Leak = { ipHidden: boolean; dnsHidden: boolean; ip?: string } | null;
type Speed = { downMbps: number; upMbps: number; pingMs: number } | null;

export function App(): ReactElement {
  const params = new URLSearchParams(window.location.search);
  const preview = params.get("preview");
  const live = !preview && Boolean(window.ghost);
  const [state, setState] = useState<AppState>(() => previewFor(preview));
  const [screen, setScreen] = useState<Screen>(() => screenFor(preview));
  const [stats, setStats] = useState<ServerStats | null>(preview ? previewStats : null);
  const [peers, setPeers] = useState<PeerRow[]>(preview ? previewPeers : []);
  const [adminError, setAdminError] = useState("");
  const [leak, setLeak] = useState<Leak>(preview ? { ipHidden: true, dnsHidden: true } : null);
  const [speed, setSpeed] = useState<Speed>(preview ? { downMbps: 84.2, upMbps: 21.6, pingMs: 18 } : null);
  const [busy, setBusy] = useState("");
  const [toast, setToast] = useState("");
  const [, setNow] = useState(Date.now());

  // Scripted connect / disconnect for the animation recordings.
  useEffect(() => {
    const anim = params.get("anim");
    if (!anim) return;
    const base = previewFor("home");
    const off: AppState = { ...base, phase: "idle", connectedAt: null, downBps: 0, upBps: 0, history: [], pingMs: null };
    const steps: Array<[number, AppState]> =
      anim === "connect"
        ? [[0, off], [300, { ...off, phase: "connecting" }], [1400, base]]
        : [[0, base], [300, { ...base, phase: "disconnecting" }], [700, off]];
    // The recorder drives the steps itself so every frame lands on an exact time.
    const scripted = window as unknown as { __steps?: number[]; __step?: (index: number) => void };
    scripted.__steps = steps.map(([at]) => at);
    scripted.__step = (index: number) => setState(steps[index][1]);
    setState(steps[0][1]);
  }, []);

  useEffect(() => {
    if (!live) return;
    void window.ghost.getState().then(setState);
    return window.ghost.onState(setState);
  }, [live]);

  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), 1000);
    return () => window.clearInterval(timer);
  }, []);

  // Server stats (devices online, ads blocked) every 20 seconds.
  useEffect(() => {
    if (!live || !state.serverReady) return;
    const load = (): void => {
      void window.ghost.command("stats").then((value) => setStats(value as ServerStats)).catch(() => undefined);
    };
    load();
    const timer = window.setInterval(load, 20000);
    return () => window.clearInterval(timer);
  }, [live, state.serverReady]);

  useEffect(() => {
    if (live && state.phase === "connected" && !leak) void runLeak();
    if (state.phase !== "connected" && live) setLeak(null);
  }, [live, state.phase]);

  useEffect(() => {
    if (live && screen === "admin" && state.adminUnlocked) void loadPeers();
  }, [live, screen, state.adminUnlocked]);

  function flash(text: string): void {
    setToast(text);
    window.setTimeout(() => setToast(""), 2200);
  }

  async function command<T>(name: string, payload?: Record<string, unknown>): Promise<T | null> {
    if (!live) return null;
    const result = await window.ghost.command(name, payload);
    if (result && typeof result === "object" && "phase" in result) setState(result as AppState);
    return result as T;
  }

  async function toggle(): Promise<void> {
    if (!live) return;
    if (state.phase === "connecting" || state.phase === "disconnecting") return;
    setState(await (state.phase === "connected" ? window.ghost.disconnect() : window.ghost.connect()));
  }

  async function runLeak(): Promise<void> {
    setBusy("leak");
    try {
      setLeak(await command<Leak>("leak"));
    } catch {
      setLeak({ ipHidden: false, dnsHidden: false });
    }
    setBusy("");
  }

  async function runSpeed(): Promise<void> {
    if (!live) return;
    setBusy("speed");
    try {
      setSpeed(await command<Speed>("speed"));
    } catch (error) {
      flash(error instanceof Error ? cleanError(error.message) : "The speed test didn't finish.");
    }
    setBusy("");
  }

  async function loadPeers(): Promise<void> {
    setAdminError("");
    try {
      const value = await command<{ peers: PeerRow[] }>("peers");
      setPeers(value?.peers ?? []);
    } catch (error) {
      setAdminError(error instanceof Error ? cleanError(error.message) : "Couldn't load your network.");
    }
  }

  async function kick(id: string, block: boolean): Promise<void> {
    try {
      await command(block ? "block" : "kick", { id });
      flash(block ? "Blocked. That device can't come back." : "Kicked. They can rejoin with the app.");
    } catch (error) {
      setAdminError(error instanceof Error ? cleanError(error.message) : "That didn't work.");
    }
    await loadPeers();
  }

  async function copyLink(): Promise<void> {
    await navigator.clipboard.writeText(DOWNLOAD_LINK).catch(() => undefined);
    flash("Download link copied");
  }

  const props: ScreenProps = { state, stats, leak, speed, busy, toggle, runLeak, runSpeed, command, copyLink, setScreen };

  return (
    <div className="gv">
      <div className="aurora" aria-hidden />
      <nav className="rail" aria-label="GhostVPN">
        <img className="logo" src={appIconUrl} alt="GhostVPN" />
        <RailButton label="Home" active={screen === "home"} onClick={() => setScreen("home")}>
          <IconShield />
        </RailButton>
        <RailButton label="Invite friends" active={screen === "invite"} onClick={() => setScreen("invite")}>
          <IconPlus />
        </RailButton>
        <RailButton label="Admin" active={screen === "admin"} onClick={() => setScreen("admin")}>
          <IconCrown />
        </RailButton>
        <div className="grow" />
        <RailButton label="Settings" active={screen === "settings"} onClick={() => setScreen("settings")}>
          <IconGear />
        </RailButton>
      </nav>
      <main className="panel">
        <div key={screen} className="screen-in">
          {screen === "home" ? <Home {...props} /> : null}
          {screen === "invite" ? <Invite {...props} /> : null}
          {screen === "admin" ? (
            <Admin {...props} peers={peers} error={adminError} reload={loadPeers} kick={kick} />
          ) : null}
          {screen === "settings" ? <Settings {...props} /> : null}
        </div>
      </main>
      {toast || state.message ? <div className="toast">{toast || state.message}</div> : null}
    </div>
  );
}

type ScreenProps = {
  state: AppState;
  stats: ServerStats | null;
  leak: Leak;
  speed: Speed;
  busy: string;
  toggle: () => Promise<void>;
  runLeak: () => Promise<void>;
  runSpeed: () => Promise<void>;
  command: <T>(name: string, payload?: Record<string, unknown>) => Promise<T | null>;
  copyLink: () => Promise<void>;
  setScreen: (screen: Screen) => void;
};

function Home({ state, stats, leak, busy, toggle, runLeak, runSpeed, speed, command, setScreen }: ScreenProps): ReactElement {
  const on = state.phase === "connected";
  const working = state.phase === "connecting" || state.phase === "disconnecting";
  const title = on ? "You're in" : state.phase === "connecting" ? "Connecting" : state.phase === "disconnecting" ? "Going quiet" : state.phase === "error" ? "Not connected" : "Standing by";
  const subtitle = on
    ? state.connectOnLaunch ? "Connected automatically" : "Connected"
    : state.phase === "connecting" ? "Opening the tunnel to London" : state.phase === "error" ? "Tap the reaper to try again" : "Tap the reaper to connect";
  return (
    <div className="home">
      <section className="left">
        <span className="pill">LONDON</span>
        <h1 className="title">{title}</h1>
        <p className="subtitle">{subtitle}</p>
        <Orb on={on} busy={working} onClick={() => void toggle()} connectedUrl={connectedUrl} disconnectedUrl={disconnectedUrl} />
        <button className="link-button" type="button" onClick={() => void toggle()} disabled={working}>
          {on ? "Disconnect" : working ? "Please wait" : "Connect"}
        </button>
        <div className="glass speed-card">
          <div className="row-between">
            <span className="card-title">Live speed</span>
            <button className="mini" type="button" onClick={() => void runSpeed()} disabled={!on || busy === "speed"}>
              {busy === "speed" ? "Testing…" : speed ? `${speed.downMbps.toFixed(1)} ↓ ${speed.upMbps.toFixed(1)} ↑ Mbps` : "Speed test"}
            </button>
          </div>
          <Waves values={on ? state.history : []} />
        </div>
      </section>
      <section className="right">
        <div className="glass location">
          <UkFlag />
          <div>
            <strong>{state.location}</strong>
            <span>{on && state.pingMs !== null ? `${state.pingMs} ms` : "—"}</span>
            <em className={on ? "badge on" : "badge"}>{on ? "Connected" : state.phase === "connecting" ? "Connecting" : "Off"}</em>
          </div>
        </div>
        <div className={on ? "ip-pill on" : "ip-pill"}>{on ? "IP Hidden" : "IP Visible"}</div>
        <div className="two">
          <CheckTile title="Kill switch" on={state.killSwitch} onClick={() => void window.ghost?.setKillSwitch(!state.killSwitch)} />
          <CheckTile title="Ghost Mode" on={state.ghostMode} onClick={() => void command("ghost", { enabled: !state.ghostMode })} />
        </div>
        <div className="glass leak">
          <div>
            <button className="card-title plain" type="button" onClick={() => void runLeak()} disabled={!on || busy === "leak"}>
              {busy === "leak" ? "Checking…" : "Leak check"}
            </button>
            <Check ok={Boolean(on && leak?.ipHidden)} label="IP hidden" />
            <Check ok={Boolean(on && leak?.dnsHidden)} label="DNS hidden" />
          </div>
          <div className="leak-right">
            <span>{stats?.blocked != null ? `${stats.blocked.toLocaleString("en-GB")} ads & trackers` : "— ads & trackers"}</span>
            <span>{stats?.queries != null ? `${stats.queries.toLocaleString("en-GB")} lookups` : ""}</span>
            <button className="mini" type="button" onClick={() => setScreen("invite")}>Invite friends</button>
          </div>
        </div>
        <div className="two">
          <Tile label="SESSION" value={session(state)} />
          <Tile label="DATA" value={on ? formatBytes((state.rxBytes ?? 0) + (state.txBytes ?? 0)) : formatBytes(state.monthBytes)} />
          <Tile label="DOWN" value={on ? `${mbps(state.downBps)} Mbps` : "—"} arrow="↘" />
          <Tile label="UP" value={on ? `${mbps(state.upBps)} Mbps` : "—"} arrow="↗" />
        </div>
      </section>
    </div>
  );
}

function Invite({ stats, copyLink }: ScreenProps): ReactElement {
  const [qr, setQr] = useState("");
  useEffect(() => {
    void QRCode.toDataURL(DOWNLOAD_LINK, { margin: 1, width: 420, color: { dark: "#0b0d16", light: "#ffffff" } }).then(setQr);
  }, []);
  return (
    <div className="page">
      <h1 className="page-title">Invite friends</h1>
      <p className="page-sub">A private tunnel for you and a few friends.</p>
      <div className="invite">
        <div className="glass qr-card">{qr ? <img src={qr} alt="QR code for the GhostVPN download" /> : null}</div>
        <div className="invite-side">
          <div className="glass link-box">{DOWNLOAD_LINK.replace("https://", "")}</div>
          <div className="buttons">
            <button className="primary" type="button" onClick={() => void copyLink()}>Copy link</button>
            <button className="ghost-btn" type="button" onClick={() => void window.open(DOWNLOAD_LINK)}>Open page</button>
          </div>
          <p className="muted">
            They scan it or open the link, install GhostVPN and open it. It joins London and connects by itself. Nothing else to set up.
          </p>
          <p className="online-dot">{stats?.online != null ? `${stats.online} ${stats.online === 1 ? "device" : "devices"} online now` : "Friends online: —"}</p>
        </div>
      </div>
    </div>
  );
}

function Admin({
  state,
  stats,
  copyLink,
  command,
  setScreen,
  peers,
  error,
  reload,
  kick,
}: ScreenProps & { peers: PeerRow[]; error: string; reload: () => Promise<void>; kick: (id: string, block: boolean) => Promise<void> }): ReactElement {
  const [token, setToken] = useState("");
  const online = peers.filter(isOnline).length || stats?.online || 0;
  const total = peers.reduce((sum, peer) => sum + (peer.transferRx ?? 0) + (peer.transferTx ?? 0), 0) || stats?.transferBytes || 0;
  const alertBytes = state.dataAlertGb * 1_000_000_000;
  if (!state.adminUnlocked) {
    return (
      <div className="page">
        <h1 className="page-title">Admin</h1>
        <p className="page-sub">Your private network</p>
        <div className="glass unlock">
          <p>Paste the admin token from your server's credentials file. It stays on this PC.</p>
          <input type="password" value={token} onChange={(event) => setToken(event.target.value)} placeholder="Admin token" />
          <button className="primary" type="button" disabled={token.trim().length < 8} onClick={() => void command("admin", { token: token.trim() })}>
            Unlock
          </button>
        </div>
      </div>
    );
  }
  return (
    <div className="page">
      <h1 className="page-title">Admin</h1>
      <p className="page-sub">Your private network</p>
      <div className="three">
        <div className="glass stat-pill"><b>{online}</b> online</div>
        <div className="glass stat-pill"><b>{formatBytes(total)}</b> total</div>
        <div className="glass stat-pill"><b>London</b></div>
      </div>
      <div className="glass peers">
        {peers.length === 0 ? <p className="muted pad">{error || "No devices yet."}</p> : null}
        {peers.map((peer) => (
          <div className="peer" key={peer.clientId}>
            <IconUser />
            <span className="peer-name">{peer.name}</span>
            <span className="peer-role">{peer.name === state.networkName || /zane/i.test(peer.name) ? "You" : "Friend"}</span>
            <span className="peer-data">{formatBytes((peer.transferRx ?? 0) + (peer.transferTx ?? 0))}</span>
            <span className={peer.blocked ? "peer-status blocked" : isOnline(peer) ? "peer-status on" : "peer-status"}>
              {peer.blocked ? "Blocked" : isOnline(peer) ? "Connected" : "Offline"}
            </span>
            <span className="peer-actions">
              {!peer.blocked ? (
                <>
                  <button className="mini" type="button" onClick={() => void kick(peer.clientId, false)}>Kick</button>
                  <button className="mini" type="button" onClick={() => void kick(peer.clientId, true)}>Block</button>
                </>
              ) : null}
            </span>
          </div>
        ))}
        {error && peers.length > 0 ? <p className="error pad">{error}</p> : null}
      </div>
      <div className="admin-bottom">
        <div className="glass buttons-card">
          <button className="primary" type="button" onClick={() => setScreen("invite")}>Invite friends</button>
          <button className="ghost-btn" type="button" onClick={() => void copyLink()}>Copy link</button>
          <button className="ghost-btn" type="button" onClick={() => void reload()}>Refresh</button>
        </div>
        <div className="glass alerts">
          <span className="card-title">Data alerts</span>
          <div className="bar"><i style={{ width: `${Math.min(100, (state.monthBytes / Math.max(1, alertBytes)) * 100)}%` }} /></div>
          <span className="muted small">{formatBytes(state.monthBytes)} of {state.dataAlertGb} GB used this month</span>
        </div>
      </div>
      <button className="text-button" type="button" onClick={() => void command("admin", { token: "" })}>Lock admin</button>
    </div>
  );
}

function Settings({ state, command, speed, busy, runSpeed }: ScreenProps): ReactElement {
  const [network, setNetwork] = useState("");
  return (
    <div className="page settings">
      <h1 className="page-title">Settings</h1>
      <p className="page-sub">Protection that starts itself</p>
      <div className="settings-grid">
        <div>
          <Toggle title="Auto-connect" body="Connect as soon as GhostVPN opens." on={state.connectOnLaunch} onChange={(v) => void command("launch", { enabled: v })} />
          <Toggle title="Kill switch" body="Block all traffic if the tunnel drops (Windows Firewall)." on={state.killSwitch} onChange={(v) => void window.ghost?.setKillSwitch(v)} />
          <Toggle title="Ghost Mode" body="Ad blocking, leak check and kill switch together." on={state.ghostMode} onChange={(v) => void command("ghost", { enabled: v })} />
          <Toggle title="Block ads and trackers" body="London's AdGuard filters DNS for you." on={state.adBlock} onChange={(v) => void command("adblock", { enabled: v })} />
          <Toggle title="Start with Windows" body="Bring the tunnel up when you sign in." on={state.startOnBoot} onChange={(v) => void window.ghost?.setStartOnBoot(v)} />
          <Toggle title="Gaming mode" body="Smaller packets (MTU 1280) for steadier game ping." on={state.gamingMode} onChange={(v) => void command("gaming", { enabled: v })} />
        </div>
        <div>
          <div className="glass block">
            <span className="card-title">Smart Wi-Fi</span>
            <p className="muted small">GhostVPN auto-connects everywhere except trusted networks.</p>
            {state.trustedNetworks.map((name) => (
              <div className="trusted" key={name}>
                <span>{name}</span>
                <button className="mini" type="button" onClick={() => void command("untrust", { name })}>Remove</button>
              </div>
            ))}
            <div className="trusted">
              <input value={network} onChange={(event) => setNetwork(event.target.value)} placeholder={state.networkName || "Wi-Fi name"} />
              <button className="mini" type="button" onClick={() => { void command("trust", { name: network }); setNetwork(""); }}>Trust</button>
            </div>
          </div>
          <div className="glass block">
            <span className="card-title">Data alerts</span>
            <div className="chips">
              {[0, 10, 50, 100].map((gb) => (
                <button key={gb} className={state.dataAlertGb === gb ? "chip on" : "chip"} type="button" onClick={() => void command("alert", { gb })}>
                  {gb === 0 ? "Off" : `${gb} GB`}
                </button>
              ))}
            </div>
          </div>
          <div className="glass block">
            <div className="row-between">
              <span className="card-title">Speed test</span>
              <button className="mini" type="button" disabled={state.phase !== "connected" || busy === "speed"} onClick={() => void runSpeed()}>
                {busy === "speed" ? "Testing…" : "Run"}
              </button>
            </div>
            <p className="speed-result">
              {speed ? <>{speed.downMbps.toFixed(1)} <small>Mbps down</small> {speed.upMbps.toFixed(1)} <small>Mbps up</small> {speed.pingMs} <small>ms</small></> : <small>Through the tunnel to London</small>}
            </p>
          </div>
          <p className="muted small about">GhostVPN {state.version} · WireGuard built in · {state.wireguardInstalled ? "tunnel service ready" : "tunnel service missing"}</p>
        </div>
      </div>
    </div>
  );
}

// ------------------------------------------------------------------ pieces

function RailButton({ label, active, onClick, children }: { label: string; active: boolean; onClick: () => void; children: ReactNode }): ReactElement {
  return (
    <button className={active ? "rail-btn active" : "rail-btn"} type="button" title={label} aria-label={label} onClick={onClick}>
      {children}
    </button>
  );
}

function CheckTile({ title, on, onClick }: { title: string; on: boolean; onClick: () => void }): ReactElement {
  return (
    <button className="glass check-tile" type="button" onClick={onClick}>
      <span>
        <strong>{title}</strong>
        <small>{on ? "On" : "Off"}</small>
      </span>
      <i className={on ? "tick on" : "tick"}>✓</i>
    </button>
  );
}

function Check({ ok, label }: { ok: boolean; label: string }): ReactElement {
  return (
    <span className={ok ? "check ok" : "check"}>
      <i>✓</i>
      {label}
    </span>
  );
}

function Tile({ label, value, arrow }: { label: string; value: string; arrow?: string }): ReactElement {
  return (
    <div className="glass tile">
      <span>{label}</span>
      <strong>{value}</strong>
      {arrow ? <em>{arrow}</em> : null}
    </div>
  );
}

function Toggle({ title, body, on, onChange }: { title: string; body: string; on: boolean; onChange: (value: boolean) => void }): ReactElement {
  return (
    <button className="glass toggle" type="button" onClick={() => onChange(!on)} aria-pressed={on}>
      <span>
        <strong>{title}</strong>
        <small>{body}</small>
      </span>
      <i className={on ? "switch on" : "switch"} />
    </button>
  );
}

function Waves({ values }: { values: number[] }): ReactElement {
  const ref = useRef<SVGSVGElement>(null);
  const w = 300;
  const h = 96;
  const data = values.length > 1 ? values : [];
  const max = Math.max(1, ...data);
  const points = data.map((v, i) => [(i / (data.length - 1)) * w, h - 8 - (v / max) * (h - 20)]);
  const line = points.map(([x, y], i) => (i === 0 ? `M${x},${y}` : `L${x},${y}`)).join(" ");
  const back = points.map(([x, y], i) => `${i === 0 ? "M" : "L"}${x},${Math.min(h, y + 14 + Math.sin(i) * 6)}`).join(" ");
  return (
    <svg ref={ref} className="waves" viewBox={`0 0 ${w} ${h}`} preserveAspectRatio="none">
      <defs>
        <linearGradient id="wv1" x1="0" y1="0" x2="1" y2="0">
          <stop offset="0" stopColor="#8cf5d2" stopOpacity="0.9" />
          <stop offset="1" stopColor="#a78bfa" stopOpacity="0.9" />
        </linearGradient>
        <linearGradient id="wv2" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0" stopColor="#a78bfa" stopOpacity="0.55" />
          <stop offset="1" stopColor="#a78bfa" stopOpacity="0.05" />
        </linearGradient>
      </defs>
      {data.length > 1 ? (
        <>
          <path d={`${back} L${w},${h} L0,${h} Z`} fill="url(#wv2)" />
          <path d={`${line} L${w},${h} L0,${h} Z`} fill="url(#wv1)" opacity="0.75" />
        </>
      ) : (
        <path d={`M0,${h - 10} L${w},${h - 10}`} stroke="rgba(255,255,255,0.18)" strokeWidth="2" fill="none" />
      )}
    </svg>
  );
}

function UkFlag(): ReactElement {
  return (
    <svg className="flag" viewBox="0 0 60 60" aria-label="United Kingdom">
      <clipPath id="fc"><circle cx="30" cy="30" r="30" /></clipPath>
      <g clipPath="url(#fc)">
        <rect width="60" height="60" fill="#012169" />
        <path d="M0,0 L60,60 M60,0 L0,60" stroke="#fff" strokeWidth="12" />
        <path d="M0,0 L60,60 M60,0 L0,60" stroke="#C8102E" strokeWidth="5" />
        <path d="M30,0 V60 M0,30 H60" stroke="#fff" strokeWidth="18" />
        <path d="M30,0 V60 M0,30 H60" stroke="#C8102E" strokeWidth="10" />
      </g>
    </svg>
  );
}

const icon = { width: 22, height: 22, viewBox: "0 0 24 24", fill: "none", stroke: "currentColor", strokeWidth: 1.8, strokeLinecap: "round" as const, strokeLinejoin: "round" as const };
function IconShield(): ReactElement { return <svg {...icon}><path d="M12 3l7 3v5c0 4.5-3 8.3-7 10-4-1.7-7-5.5-7-10V6z" /><path d="M12 3v18" /></svg>; }
function IconPlus(): ReactElement { return <svg {...icon}><path d="M12 5v14M5 12h14" /></svg>; }
function IconCrown(): ReactElement { return <svg {...icon}><path d="M3 8l4.5 4L12 5l4.5 7L21 8l-2 10H5z" /></svg>; }
function IconGear(): ReactElement { return <svg {...icon}><circle cx="12" cy="12" r="3" /><path d="M19.4 15a1.7 1.7 0 00.3 1.8l.1.1a2 2 0 11-2.8 2.8l-.1-.1a1.7 1.7 0 00-1.8-.3 1.7 1.7 0 00-1 1.5V21a2 2 0 11-4 0v-.1a1.7 1.7 0 00-1.1-1.5 1.7 1.7 0 00-1.8.3l-.1.1a2 2 0 11-2.8-2.8l.1-.1a1.7 1.7 0 00.3-1.8 1.7 1.7 0 00-1.5-1H3a2 2 0 110-4h.1a1.7 1.7 0 001.5-1.1 1.7 1.7 0 00-.3-1.8l-.1-.1a2 2 0 112.8-2.8l.1.1a1.7 1.7 0 001.8.3H9a1.7 1.7 0 001-1.5V3a2 2 0 114 0v.1a1.7 1.7 0 001 1.5 1.7 1.7 0 001.8-.3l.1-.1a2 2 0 112.8 2.8l-.1.1a1.7 1.7 0 00-.3 1.8V9a1.7 1.7 0 001.5 1H21a2 2 0 110 4h-.1a1.7 1.7 0 00-1.5 1z" /></svg>; }
function IconUser(): ReactElement { return <svg {...icon} width={18} height={18}><circle cx="12" cy="8" r="4" /><path d="M4 21c1.5-4 4.5-6 8-6s6.5 2 8 6" /></svg>; }

// ------------------------------------------------------------------ helpers

function screenFor(preview: string | null): Screen {
  if (preview === "admin" || preview === "invite" || preview === "settings") return preview;
  return "home";
}

function isOnline(peer: PeerRow): boolean {
  if (!peer.lastHandshake) return false;
  const stamp = Date.parse(peer.lastHandshake);
  return Number.isFinite(stamp) && Date.now() - stamp < 180_000;
}

function mbps(bitsPerSecond: number): string {
  const value = bitsPerSecond / 1_000_000;
  return value >= 100 ? value.toFixed(0) : value.toFixed(1);
}

function session(state: AppState): string {
  if (state.phase !== "connected" || !state.connectedAt) return "00:00:00";
  const seconds = Math.max(0, Math.floor((Date.now() - state.connectedAt) / 1000));
  return [Math.floor(seconds / 3600), Math.floor((seconds % 3600) / 60), seconds % 60].map((n) => String(n).padStart(2, "0")).join(":");
}

function cleanError(message: string): string {
  return message.replace(/^Error invoking remote method '[^']+': (\w*Error: )?/, "");
}
