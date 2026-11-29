import { useEffect, useLayoutEffect, useRef, useState, type ReactElement, type ReactNode } from "react";
import QRCode from "qrcode";
import flixLogo from "./assets/apps/ghostflix.png";
import gamesLogo from "./assets/apps/ghostgames.png";
import chatLogo from "./assets/apps/ghostchat.png";
import hubLogo from "./assets/apps/ghostapps.png";
import appIconUrl from "../../../../assets/brand/app-icon-1024.png";
import connectedUrl from "../../../../assets/brand/ghost-connected.png";
import disconnectedUrl from "../../../../assets/brand/ghost-disconnected.png";
import type { AppState, DnsMode, PeerRow, ServerStats, ThemeId } from "../shared/types";
import type { LinkVerdict as Verdict, Risk } from "../shared/linkCheck";
import { ACHIEVEMENTS, hhmm, isIpv4 } from "../shared/achievements";
import { distanceKm, Globe, SERVER } from "./Globe";
import { formatBytes } from "../shared/wg";
import { Orb } from "./Orb";
import { previewFor, previewPeers, previewStats } from "./preview";

type Screen = "home" | "stats" | "invite" | "tools" | "admin" | "settings";
type Modal =
  | { kind: "servers" } | { kind: "split" } | { kind: "profile" } | { kind: "peer"; id: string } | { kind: "lock"; then: Screen }
  | { kind: "dns" } | { kind: "schedule" } | { kind: "backup" } | { kind: "achievements" }
  | { kind: "link" } | { kind: "wifi" } | { kind: "breach" } | { kind: "qr" } | { kind: "boost" } | null;

export const DOWNLOAD_LINK = "https://github.com/GhostFaceModz/GhostVPN/releases/latest";
const ORDER: Screen[] = ["home", "stats", "invite", "tools", "admin", "settings"];
const AVATARS: Array<[string, string]> = [
  ["ghost", "👻"], ["reaper", "💀"], ["skull", "☠️"], ["bat", "🦇"], ["moon", "🌙"], ["flame", "🔥"],
  ["bolt", "⚡"], ["star", "⭐"], ["crown", "👑"], ["gem", "💎"], ["cat", "🐱"], ["fox", "🦊"],
];
const THEMES: Array<{ id: ThemeId; label: string; a: string; b: string }> = [
  { id: "violet", label: "Violet", a: "#8cf5d2", b: "#a78bfa" },
  { id: "ember", label: "Ember", a: "#ffb25c", b: "#ff5d7a" },
  { id: "ice", label: "Ice", a: "#8fe9ff", b: "#8ca8ff" },
];
const emoji = (id?: string): string => AVATARS.find(([key]) => key === id)?.[1] ?? "👻";

type Speed = { downMbps: number; upMbps: number; pingMs: number } | null;

export function App(): ReactElement {
  if (window.location.hash === "#overlay" || new URLSearchParams(window.location.search).get("preview") === "overlay") return <PingOverlay />;
  return <MainApp />;
}

/** Gaming ping overlay: the always-on-top mini window. Drag it anywhere. */
function PingOverlay(): ReactElement {
  const preview = new URLSearchParams(window.location.search).get("preview");
  const [state, setState] = useState<AppState>(() => previewFor(preview ? "home" : null));
  useEffect(() => {
    document.body.classList.add("overlay-body");
    if (preview || !window.ghost) return;
    void window.ghost.getState().then(setState);
    return window.ghost.onState(setState);
  }, []);
  const on = state.phase === "connected";
  const ping = on ? state.pingMs : null;
  const tone = !on ? "bad" : ping === null ? "mid" : ping < 60 ? "good" : ping < 120 ? "mid" : "bad";
  if (preview) {
    // Screenshot only: the pill at its real size over a stand-in game.
    return (
      <div className="overlay-demo">
        <div className="overlay-game">Your game</div>
        <div className="ping-overlay demo" data-theme={state.theme}>
          <i className={`ping-dot ${tone}`} />
          <b>{ping === null ? "… ms" : `${ping} ms`}</b>
          <small>LDN</small>
          <button type="button" aria-label="Close overlay">×</button>
        </div>
      </div>
    );
  }
  return (
    <div className="ping-overlay" data-theme={state.theme}>
      <i className={`ping-dot ${tone}`} />
      <b>{!on ? "VPN off" : ping === null ? "… ms" : `${ping} ms`}</b>
      <small>LDN</small>
      <button type="button" aria-label="Close overlay" onClick={() => void window.ghost?.command("overlay", { enabled: false })}>×</button>
    </div>
  );
}

function MainApp(): ReactElement {
  const params = new URLSearchParams(window.location.search);
  const preview = params.get("preview");
  const live = !preview && Boolean(window.ghost);
  const [state, setState] = useState<AppState>(() => previewFor(preview));
  const [screen, setScreenRaw] = useState<Screen>(() => screenFor(preview));
  const [dir, setDir] = useState<"up" | "down">("down");
  const [modal, setModal] = useState<Modal>(() => modalFor(preview));
  const [stats, setStats] = useState<ServerStats | null>(preview ? previewStats : null);
  const [peers, setPeers] = useState<PeerRow[]>(preview ? previewPeers : []);
  const [adminError, setAdminError] = useState("");
  const [speed, setSpeed] = useState<Speed>(preview ? { downMbps: 84.2, upMbps: 21.6, pingMs: 18 } : null);
  const [busy, setBusy] = useState("");
  const [toast, setToast] = useState("");
  const [, setNow] = useState(Date.now());

  function go(next: Screen, force = false): void {
    if ((next === "settings" || next === "admin") && state.locked && !force) {
      setModal({ kind: "lock", then: next });
      return;
    }
    setDir(ORDER.indexOf(next) >= ORDER.indexOf(screen) ? "down" : "up");
    setScreenRaw(next);
  }

  // Scripted recordings: connect / disconnect, and the rail sliding between pages.
  useEffect(() => {
    const anim = params.get("anim");
    if (!anim) return;
    const scripted = window as unknown as { __steps?: number[]; __step?: (index: number) => void };
    if (anim === "nav") {
      const pages: Screen[] = ["home", "stats", "invite", "admin", "settings", "home"];
      scripted.__steps = pages.map((_, i) => i * 650);
      scripted.__step = (index: number) => {
        setScreenRaw((current) => {
          setDir(ORDER.indexOf(pages[index]) >= ORDER.indexOf(current) ? "down" : "up");
          return pages[index];
        });
      };
      return;
    }
    const base = previewFor("home");
    const off: AppState = { ...base, phase: "idle", connectedAt: null, downBps: 0, upBps: 0, history: [], pingMs: null, leak: { checking: false, ipHidden: null, dnsHidden: null, ip: "" } };
    const steps: Array<[number, AppState]> =
      anim === "connect"
        ? [[0, off], [300, { ...off, phase: "connecting" }], [1400, base]]
        : [[0, base], [300, { ...base, phase: "disconnecting" }], [700, off]];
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
    if (live && screen === "admin" && state.adminUnlocked) void loadPeers();
  }, [live, screen, state.adminUnlocked]);

  useEffect(() => {
    if (live && stats?.blocked != null) void window.ghost.command("blocked", { total: stats.blocked }).catch(() => undefined);
  }, [live, stats?.blocked]);

  function flash(text: string): void {
    setToast(text);
    window.setTimeout(() => setToast(""), 2400);
  }

  async function command<T>(name: string, payload?: Record<string, unknown>): Promise<T | null> {
    if (!live) return null;
    const result = await window.ghost.command(name, payload);
    if (result && typeof result === "object" && "phase" in result) setState(result as AppState);
    return result as T;
  }

  async function safe(name: string, payload?: Record<string, unknown>, ok?: string): Promise<boolean> {
    try {
      await command(name, payload);
      if (ok) flash(ok);
      return true;
    } catch (error) {
      flash(error instanceof Error ? cleanError(error.message) : "That didn't work.");
      return false;
    }
  }

  async function toggle(): Promise<void> {
    if (!live) return;
    if (state.phase === "disconnecting" || (state.phase === "connecting" && !state.reconnecting)) return;
    setState(await (state.phase === "connected" || state.reconnecting ? window.ghost.disconnect() : window.ghost.connect()));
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

  async function copyLink(): Promise<void> {
    await navigator.clipboard.writeText(DOWNLOAD_LINK).catch(() => undefined);
    flash("Download link copied");
    if (live) void window.ghost.command("invited").catch(() => undefined);
  }

  const props: ScreenProps = { state, stats, speed, busy, toggle, runSpeed, command, safe, copyLink, go, setModal, peers, adminError, loadPeers, flash };

  return (
    <div className="gv" data-theme={state.theme}>
      <div className="aurora" aria-hidden />
      <GlassRail screen={screen} go={go} showAdmin={state.adminUnlocked || !live} />
      <main className="panel">
        <div key={screen} className={`screen-in ${dir}`}>
          {screen === "home" ? <Home {...props} /> : null}
          {screen === "stats" ? <Stats {...props} /> : null}
          {screen === "invite" ? <Invite {...props} /> : null}
          {screen === "tools" ? <Tools {...props} /> : null}
          {screen === "admin" ? <Admin {...props} /> : null}
          {screen === "settings" ? <Settings {...props} /> : null}
        </div>
      </main>
      {modal ? <ModalHost modal={modal} close={() => setModal(null)} props={props} /> : null}
      {toast || state.message ? <div className="toast" role="status">{toast || state.message}</div> : null}
    </div>
  );
}

type ScreenProps = {
  state: AppState;
  stats: ServerStats | null;
  speed: Speed;
  busy: string;
  toggle: () => Promise<void>;
  runSpeed: () => Promise<void>;
  command: <T>(name: string, payload?: Record<string, unknown>) => Promise<T | null>;
  safe: (name: string, payload?: Record<string, unknown>, ok?: string) => Promise<boolean>;
  copyLink: () => Promise<void>;
  go: (screen: Screen, force?: boolean) => void;
  setModal: (modal: Modal) => void;
  peers: PeerRow[];
  adminError: string;
  loadPeers: () => Promise<void>;
  flash: (text: string) => void;
};

// ------------------------------------------------------------------ glass rail

/** GhostFlix-style glass dock, upright: a gradient pill slides to the active page on a springy curve. */
function GlassRail({ screen, go, showAdmin }: { screen: Screen; go: (s: Screen) => void; showAdmin: boolean }): ReactElement {
  const items: Array<[Screen, string, () => ReactElement]> = [
    ["home", "Home", IconShield],
    ["stats", "Stats", IconBars],
    ["invite", "Invite", IconPlus],
    ["tools", "Tools", IconWrench],
    ...(showAdmin ? ([["admin", "Admin", IconCrown]] as Array<[Screen, string, () => ReactElement]>) : []),
    ["settings", "Settings", IconGear],
  ];
  const refs = useRef<Record<string, HTMLButtonElement | null>>({});
  const [box, setBox] = useState<{ y: number; h: number } | null>(null);
  useLayoutEffect(() => {
    const el = refs.current[screen];
    if (el) setBox({ y: el.offsetTop, h: el.offsetHeight });
  }, [screen, showAdmin]);
  return (
    <nav className="rail" aria-label="GhostVPN">
      <img className="logo" src={appIconUrl} alt="GhostVPN" />
      <div className="dock">
        {box ? <span className="dock-pill" style={{ transform: `translateY(${box.y}px)`, height: box.h }} aria-hidden /> : null}
        {items.map(([key, label, Icon]) => (
          <button
            key={key}
            ref={(el) => { refs.current[key] = el; }}
            type="button"
            className={screen === key ? "dock-btn active" : "dock-btn"}
            aria-label={label}
            aria-current={screen === key ? "page" : undefined}
            onClick={() => go(key)}
            title={label}
          >
            <span className="dock-icon"><Icon /></span>
            <span className="dock-label">{label}</span>
          </button>
        ))}
      </div>
      <div className="grow" />
    </nav>
  );
}

// ------------------------------------------------------------------ home

function Home({ state, stats, busy, toggle, runSpeed, speed, command, go, setModal, flash }: ScreenProps): ReactElement {
  const on = state.phase === "connected";
  const working = state.phase === "connecting" || state.phase === "disconnecting";
  const title = state.reconnecting ? "Reconnecting" : on ? "You're in" : state.phase === "connecting" ? "Connecting" : state.phase === "disconnecting" ? "Going quiet" : state.phase === "error" ? "Not connected" : "Standing by";
  const subtitle = state.reconnecting
    ? "The connection dropped. Bringing it back…"
    : on ? (state.connectOnLaunch ? "Connected automatically" : "Connected")
    : state.phase === "connecting" ? "Opening the tunnel to London" : state.phase === "error" ? "Tap to try again" : "Tap to connect!";
  const quality = qualityOf(on ? state.pingMs : null, state.reconnecting);
  const ip = !on ? "IP Visible" : state.leak.ipHidden === false ? "IP Visible" : state.leak.ipHidden === null ? "Checking IP…" : "IP Hidden";
  return (
    <div className="home">
      <section className="left">
        <span className="pill">LONDON</span>
        <h1 className="title">{title}</h1>
        <p className="subtitle">{subtitle}</p>
        <Orb on={on} busy={working} onClick={() => void toggle()} connectedUrl={connectedUrl} disconnectedUrl={disconnectedUrl} />
        <button className="link-button" type="button" onClick={() => void toggle()} disabled={working && !state.reconnecting}>
          {on || state.reconnecting ? "Disconnect" : working ? "Please wait" : "Connect"}
        </button>
        {!state.profile && (state.phase === "error" || state.message) ? <JoinCard command={command} flash={flash} /> : null}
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
        {on && !state.tourDone ? (
          <div className="glass tour">
            <strong>Welcome to GhostVPN</strong>
            <span>You're hidden behind London. Pick a reaper colour in Settings, set a PIN lock, and invite friends from Invite. GhostVPN reconnects by itself if the line drops.</span>
            <button className="primary small-btn" type="button" onClick={() => void command("tour")}>Got it</button>
          </div>
        ) : null}
        {state.paused || state.banned ? (
          <div className="glass tour warn-card">
            <strong>{state.banned ? "This PC is banned" : "Paused by your admin"}</strong>
            <span>The server has switched this device's tunnel off. Ask the owner to resume it.</span>
          </div>
        ) : null}
        <button className="glass location" type="button" onClick={() => setModal({ kind: "servers" })} aria-label="Choose location">
          <UkFlag />
          <div>
            <strong>{state.location}</strong>
            <span>{on ? `${quality.label} connection` : "Click to see locations"}</span>
          </div>
          <span className="loc-right">
            {on ? <QualityBars bars={quality.bars} /> : null}
            <b>{on && state.pingMs !== null ? `${state.pingMs} ms` : "—"}</b>
          </span>
        </button>
        <div className={on && state.leak.ipHidden !== false ? "ip-pill on" : "ip-pill"}>{ip}</div>
        <MapCard state={state} />
        <div className="two">
          <CheckTile title="Kill switch" on={state.killSwitch} onClick={() => void window.ghost?.setKillSwitch(!state.killSwitch)} />
          <CheckTile title="Ghost Mode" on={state.ghostMode} onClick={() => void command("ghost", { enabled: !state.ghostMode })} />
        </div>
        <div className="glass leak">
          <div>
            <button className="card-title plain" type="button" onClick={() => void command("leak")} disabled={!on || state.leak.checking}>
              {state.leak.checking ? "Checking…" : "Leak check"}
            </button>
            <Check ok={on ? state.leak.ipHidden : null} label="IP hidden" />
            <Check ok={on ? state.leak.dnsHidden : null} label="DNS hidden" />
          </div>
          <div className="leak-right">
            <span>{stats?.blocked != null ? `${stats.blocked.toLocaleString("en-GB")} ads & trackers` : "— ads & trackers"}</span>
            <span>{stats?.queries != null ? `${stats.queries.toLocaleString("en-GB")} lookups` : ""}</span>
            <button className="mini" type="button" onClick={() => go("invite")}>Invite friends</button>
            <button className="mini" type="button" onClick={() => go("tools")}>Tools</button>
          </div>
        </div>
        <div className="two">
          <Tile label="SESSION" value={session(state)} />
          <Tile label="DATA" value={on ? formatBytes((state.rxBytes ?? 0) + (state.txBytes ?? 0)) : formatBytes(state.monthBytes)} />
          <Tile label="DOWN" value={on ? `${mbps(state.downBps)} Mbps` : "—"} arrow="↘" />
          <Tile label="UP" value={on ? `${mbps(state.upBps)} Mbps` : "—"} arrow="↗" />
        </div>
        <GhostApps command={command} />
      </section>
    </div>
  );
}

// ------------------------------------------------------------------ stats

function Stats({ state, stats, speed, busy, runSpeed }: ScreenProps): ReactElement {
  const [monthly, setMonthly] = useState(false);
  const on = state.phase === "connected";
  const series = monthly ? state.usageMonthly : state.usageDaily;
  const total = series.reduce((sum, [, v]) => sum + v, 0);
  const blocked24 = (stats?.blockedSeries ?? []).reduce((a, b) => a + b, 0);
  return (
    <div className="page wide">
      <h1 className="page-title">Usage</h1>
      <p className="page-sub">This session and your history</p>
      <div className="stats-grid">
        <div className="glass gblock">
          <div className="row-between"><span className="card-title">This session</span><span className="muted">{session(state)}</span></div>
          <div className="big">{on ? formatBytes((state.rxBytes ?? 0) + (state.txBytes ?? 0)) : "—"}</div>
          <Waves values={on ? state.history : []} />
        </div>
        <div className="tiles4">
          <Tile label="DOWN" value={formatBytes(on ? state.rxBytes : null)} />
          <Tile label="UP" value={formatBytes(on ? state.txBytes : null)} />
          <Tile label="PING" value={on && state.pingMs !== null ? `${state.pingMs} ms` : "—"} />
          <Tile label="THIS MONTH" value={formatBytes(state.monthBytes)} />
        </div>
        <div className="glass gblock">
          <div className="row-between">
            <span className="card-title">Data on this PC</span>
            <div className="seg" role="tablist">
              <button type="button" className={!monthly ? "on" : ""} onClick={() => setMonthly(false)}>Daily</button>
              <button type="button" className={monthly ? "on" : ""} onClick={() => setMonthly(true)}>Monthly</button>
            </div>
          </div>
          <span className="muted small">{formatBytes(total)} {monthly ? "in 6 months" : "in 14 days"}</span>
          <Bars values={series.map(([, v]) => v)} labels={series.map(([k]) => (monthly ? monthName(k) : k.slice(-2)))} every={monthly ? 1 : 2} />
        </div>
        <div className="glass gblock">
          <div className="row-between"><span className="card-title">Ads & trackers blocked</span><span className="muted small">whole server</span></div>
          <span className="muted small">Last 24 hours: {blocked24.toLocaleString("en-GB")} · all time {stats?.blocked?.toLocaleString("en-GB") ?? "—"}</span>
          <Bars values={stats?.blockedSeries ?? []} labels={(stats?.blockedSeries ?? []).map((_, i) => `${i - 23}h`)} every={6} />
        </div>
        <div className="glass gblock span2">
          <div className="row-between">
            <span className="card-title">Speed test</span>
            <button className="mini" type="button" onClick={() => void runSpeed()} disabled={!on || busy === "speed"}>{busy === "speed" ? "Testing…" : on ? "Run" : "Connect first"}</button>
          </div>
          <div className="speed-result">
            {speed ? speed.downMbps.toFixed(1) : "—"} <small>Mbps down</small> {speed ? speed.upMbps.toFixed(1) : "—"} <small>Mbps up</small> {speed ? speed.pingMs : "—"} <small>ms</small>
          </div>
        </div>
      </div>
    </div>
  );
}

// ------------------------------------------------------------------ invite

type PendingInvite = { prefix: string; label: string; expiresAt: number | null; uses: number; maxUses: number; expired: boolean };
type NewInvite = { label: string; url: string; message: string; expiresAt: number | null };

function expiresIn(at: number | null): string {
  if (at == null) return "No expiry";
  const left = at - Date.now() / 1000;
  if (left <= 0) return "Expired";
  const days = Math.floor(left / 86400);
  return days >= 1 ? `Expires in ${days} day${days === 1 ? "" : "s"}` : `Expires in ${Math.max(1, Math.floor(left / 3600))} h`;
}

function Invite({ stats, copyLink, state, go, command, safe, flash }: ScreenProps): ReactElement {
  const isAdmin = state.deviceAdmin || state.adminUnlocked;
  const [qr, setQr] = useState("");
  const [label, setLabel] = useState("");
  const [making, setMaking] = useState(false);
  const [made, setMade] = useState<NewInvite | null>(null);
  const [madeQr, setMadeQr] = useState("");
  const [pending, setPending] = useState<PendingInvite[]>([]);
  const [error, setError] = useState("");
  const sample = new URLSearchParams(window.location.search).get("preview");
  useEffect(() => {
    void QRCode.toDataURL(DOWNLOAD_LINK, { margin: 1, width: 420, color: { dark: "#0b0d16", light: "#ffffff" } }).then(setQr);
    if (sample) {
      // Screenshot only: sample data, nothing is sent anywhere.
      const url = "https://ghost.example/i/K7QX-2M9D-HT4P";
      setMade({ label: "Sam", url, message: `Join my London VPN: tap this link, install GhostVPN, open it and you're connected.\n\n${url}`, expiresAt: Date.now() / 1000 + 7 * 86400 });
      void QRCode.toDataURL(url, { margin: 1, width: 420, color: { dark: "#0b0d16", light: "#ffffff" } }).then(setMadeQr);
      setPending([
        { prefix: "N4PW", label: "Maya-tablet", expiresAt: Date.now() / 1000 + 5 * 86400, uses: 0, maxUses: 1, expired: false },
        { prefix: "R8CD", label: "Luis", expiresAt: Date.now() / 1000 + 2 * 86400, uses: 0, maxUses: 1, expired: false },
      ]);
    }
  }, []);
  const loadPending = async (): Promise<void> => {
    if (!isAdmin || sample) return;
    try {
      const reply = await window.ghost.command("inviteList");
      const rows = ((reply as { invites?: PendingInvite[] } | null)?.invites ?? []).filter((item) => !item.expired && item.uses < item.maxUses);
      setPending(rows);
      setError("");
    } catch (failure) {
      setError(failure instanceof Error ? failure.message.replace(/^Error invoking remote method '[^']+': (Error: )?/, "") : "Couldn't load invites.");
    }
  };
  useEffect(() => { void loadPending(); }, [isAdmin]);
  const create = async (): Promise<void> => {
    setMaking(true);
    setError("");
    try {
      const reply = (await window.ghost.command("inviteCreate", { label: label.trim() || "friend" })) as { url?: string; invite?: string; message?: string; label?: string; expiresAt?: number | null };
      const url = reply.url || reply.invite || "";
      if (!url) throw new Error("The server didn't return an invite.");
      setMade({ label: reply.label || label || "friend", url, message: reply.message || `Join my GhostVPN: ${url}`, expiresAt: reply.expiresAt ?? null });
      void QRCode.toDataURL(url, { margin: 1, width: 420, color: { dark: "#0b0d16", light: "#ffffff" } }).then(setMadeQr);
      setLabel("");
      void loadPending();
    } catch (failure) {
      setError(failure instanceof Error ? failure.message.replace(/^Error invoking remote method '[^']+': (Error: )?/, "") : "Couldn't make an invite.");
    } finally {
      setMaking(false);
    }
  };
  const revoke = async (prefix: string): Promise<void> => {
    if (await safe("inviteRevoke", { prefix }, "Invite revoked")) void loadPending();
  };
  const share = async (text: string): Promise<void> => {
    await navigator.clipboard.writeText(text);
    flash("Invite copied. Paste it into a message.");
    void command("invited");
  };
  if (isAdmin) {
    return (
      <div className="page">
        <h1 className="page-title">Invite friends</h1>
        <p className="page-sub">One tap and they're in.</p>
        <div className="invite-admin">
          <div className="glass invite-new">
            <h3>New one-time invite</h3>
            <p className="muted">Works once, then stops. Expires in 7 days. When they open the link, GhostVPN installs, joins and connects.</p>
            <div className="invite-form">
              <input className="text-input" value={label} maxLength={20} placeholder="Who is it for? (for example Sam)" onChange={(event) => setLabel(event.target.value)} />
              <button className="primary press" type="button" disabled={making} onClick={() => void create()}>{making ? "Making invite…" : "Create invite link"}</button>
            </div>
            {error ? <p className="invite-error">{error}</p> : null}
          </div>
          {made ? (
            <div className="glass invite-made pop-in">
              <div className="invite-made-head">
                <strong>Invite for {made.label}</strong>
                <span className="good-text">Single use · {expiresIn(made.expiresAt).toLowerCase()}</span>
              </div>
              <div className="invite-made-body">
                {madeQr ? <img className="invite-qr" src={madeQr} alt="QR code for this invite" /> : null}
                <div className="invite-made-side">
                  <div className="glass link-box">{made.url.replace("https://", "")}</div>
                  <div className="buttons">
                    <button className="primary press" type="button" onClick={() => void share(made.message)}>Copy message</button>
                    <button className="ghost-btn press" type="button" onClick={() => setMade(null)}>Done</button>
                  </div>
                </div>
              </div>
            </div>
          ) : null}
          {pending.length ? (
            <div className="invite-pending">
              <h4 className="section-label">Waiting to be used</h4>
              {pending.map((item) => (
                <div key={item.prefix} className="glass invite-row">
                  <span><strong>{item.label}</strong><small>{expiresIn(item.expiresAt)} · {item.prefix}…</small></span>
                  <button className="mini press" type="button" onClick={() => void revoke(item.prefix)}>Revoke</button>
                </div>
              ))}
            </div>
          ) : null}
          <div className="buttons invite-foot">
            <button className="ghost-btn press" type="button" onClick={() => void copyLink()}>Copy app download link</button>
            <button className="mini press" type="button" onClick={() => go("admin")}>Manage friends</button>
          </div>
          <p className="online-dot">{stats?.online != null ? `${stats.online} ${stats.online === 1 ? "device" : "devices"} online now` : "Friends online: —"}</p>
        </div>
      </div>
    );
  }
  return (
    <div className="page">
      <h1 className="page-title">Invite friends</h1>
      <p className="page-sub">A private tunnel for you and a few friends.</p>
      <div className="invite">
        <div className="glass qr-card">{qr ? <img src={qr} alt="QR code for the GhostVPN download" /> : null}</div>
        <div className="invite-side">
          <div className="glass link-box">{DOWNLOAD_LINK.replace("https://", "")}</div>
          <div className="buttons">
            <button className="primary press" type="button" onClick={() => void copyLink()}>Copy link</button>
            <button className="ghost-btn press" type="button" onClick={() => void window.open(DOWNLOAD_LINK)}>Open page</button>
          </div>
          <p className="muted">This shares the download page. To bring in a friend, ask an admin for a one-time invite link.</p>
          <p className="online-dot">{stats?.online != null ? `${stats.online} ${stats.online === 1 ? "device" : "devices"} online now` : "Friends online: —"}</p>
          <button className="mini press" type="button" onClick={() => go("admin")}>{state.adminUnlocked ? "Manage friends" : "Admin"}</button>
        </div>
      </div>
    </div>
  );
}

/** For a new PC with no tunnel: join with an invite link a friend sent. Clicking the link does this by itself. */
function JoinCard({ command, flash }: Pick<ScreenProps, "command" | "flash">): ReactElement {
  const [text, setText] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const join = async (): Promise<void> => {
    setBusy(true);
    setError("");
    const result = await command<{ ok: boolean; message?: string }>("joinInvite", { text });
    setBusy(false);
    if (result && !result.ok) setError(result.message || "That invite didn't work.");
    else if (result) flash("Joined. Connecting…");
  };
  return (
    <div className="glass join-card pop-in">
      <strong>Have an invite link?</strong>
      <p className="muted">Click the link your friend sent and GhostVPN joins by itself. Or paste it here.</p>
      <div className="invite-form">
        <input className="text-input" value={text} placeholder="Paste your invite link" onChange={(event) => setText(event.target.value)} />
        <div className="buttons">
          <button className="ghost-btn press" type="button" onClick={() => void command<string>("clipboardText").then((clip) => setText((clip ?? "").trim()))}>Paste</button>
          <button className="primary press" type="button" disabled={busy || text.trim().length < 12} onClick={() => void join()}>{busy ? "Joining…" : "Join"}</button>
        </div>
      </div>
      {error ? <p className="invite-error">{error}</p> : null}
    </div>
  );
}

// ------------------------------------------------------------------ admin

function Admin({ state, stats, copyLink, command, peers, adminError, loadPeers, setModal, safe }: ScreenProps): ReactElement {
  const [token, setToken] = useState("");
  const online = peers.filter(isOnline).length || stats?.online || 0;
  const total = peers.reduce((sum, peer) => sum + (peer.transferRx ?? 0) + (peer.transferTx ?? 0), 0) || stats?.transferBytes || 0;
  if (!state.adminUnlocked) {
    return (
      <div className="page">
        <h1 className="page-title">Admin</h1>
        <p className="page-sub">Your private network</p>
        <div className="glass unlock">
          <p>Your own devices unlock this automatically once an admin promotes them. Otherwise paste the admin token from the server's credentials file. It stays on this PC.</p>
          <input type="password" placeholder="Admin token" value={token} onChange={(event) => setToken(event.target.value)} aria-label="Admin token" />
          <button className="primary" type="button" disabled={token.trim().length < 8} onClick={() => void command("admin", { token: token.trim() })}>Unlock</button>
        </div>
      </div>
    );
  }
  return (
    <div className="page wide">
      <h1 className="page-title">Admin</h1>
      <p className="page-sub">Your private network</p>
      <div className="three">
        <div className="glass stat-pill"><b>{online}</b> online</div>
        <div className="glass stat-pill"><b>{formatBytes(total)}</b> total</div>
        <div className="glass stat-pill">London</div>
      </div>
      {state.deviceAdmin ? <div className="glass note">🔒 Unlocked by this PC's device key. No token needed.</div> : null}
      <div className="glass online-strip">
        <span className="card-title">Online now</span>
        {peers.filter(isOnline).length === 0 ? <span className="muted small">Nobody is connected right now.</span> : null}
        {peers.filter(isOnline).map((peer) => (
          <button key={peer.clientId} type="button" className="online-chip" onClick={() => setModal({ kind: "peer", id: peer.clientId })}>
            <span className="avatar on">{emoji(peer.avatar)}</span>
            <span>{peer.displayName || peer.name}</span>
            {peer.address ? <small>{peer.address}</small> : null}
          </button>
        ))}
      </div>
      <div className="glass peers">
        {peers.length === 0 ? <p className="pad muted">{adminError || "Loading…"}</p> : null}
        {peers.map((peer) => {
          const live = isOnline(peer);
          const role = peer.you ? "You" : peer.admin ? "Admin" : "Friend";
          const status = peer.banned ? "Banned" : peer.paused ? "Paused" : peer.capped ? "Capped" : peer.blocked ? "Blocked" : live ? "Connected" : "Offline";
          const used = peer.monthBytes ?? 0;
          return (
            <div className="peer" key={peer.clientId}>
              <span className={live ? "avatar on" : "avatar"}>{emoji(peer.avatar)}</span>
              <span className="peer-main">
                <span className="peer-name">{peer.displayName || peer.name}{peer.admin ? <i className="crown"> 👑</i> : null}</span>
                <small>{role} · {peer.name} · {formatBytes(used)} this month</small>
                {peer.capGb ? (
                  <span className="bar thin"><i style={{ width: `${Math.min(100, (used / (peer.capGb * 1e9)) * 100)}%` }} className={peer.capped ? "warn" : ""} /></span>
                ) : null}
              </span>
              <span className={peer.capped || peer.blocked || peer.banned || peer.paused ? "peer-status blocked" : live ? "peer-status on" : "peer-status"}>{status}{peer.capGb ? ` · cap ${peer.capGb} GB` : ""}</span>
              <span className="peer-actions">
                <button className="mini" type="button" onClick={() => setModal({ kind: "peer", id: peer.clientId })}>Edit</button>
                {!peer.you ? (
                  <button className="mini" type="button" onClick={() => void safe("peerAction", { id: peer.clientId, action: peer.paused ? "resume" : "disconnect" }, peer.paused ? "Resumed" : "Disconnected").then(loadPeers)}>
                    {peer.paused ? "Resume" : "Disconnect"}
                  </button>
                ) : null}
                {!peer.you ? (
                  <button className="mini" type="button" onClick={() => void safe("peerAction", { id: peer.clientId, action: peer.banned ? "unban" : "ban" }, peer.banned ? "Unbanned" : "Banned").then(loadPeers)}>
                    {peer.banned ? "Unban" : "Ban"}
                  </button>
                ) : null}
              </span>
            </div>
          );
        })}
      </div>
      {adminError && peers.length ? <p className="error">{adminError}</p> : null}
      <div className="admin-bottom">
        <div className="glass buttons-card">
          <button className="primary" type="button" onClick={() => void copyLink()}>Invite friends</button>
          <button className="ghost-btn" type="button" onClick={() => void loadPeers()}>Refresh</button>
        </div>
        <div className="glass alerts"><span className="muted small">Edit a device to rename it, set a monthly data cap or make it an admin. Disconnect and Ban switch a device's tunnel off and are both undoable.</span></div>
      </div>
      {!state.deviceAdmin ? <button className="text-button" type="button" onClick={() => void command("admin", { token: "" })}>Lock admin</button> : null}
    </div>
  );
}

// ------------------------------------------------------------------ settings

function Settings({ state, command, safe, setModal }: ScreenProps): ReactElement {
  const [network, setNetwork] = useState("");
  const [pin, setPin] = useState("");
  const u = state.update;
  return (
    <div className="page wide">
      <h1 className="page-title">Settings</h1>
      <p className="page-sub">Protection that starts itself</p>
      <div className="settings-grid">
        <div>
          <button className="glass nav-row" type="button" onClick={() => setModal({ kind: "profile" })}>
            <span className="avatar">{emoji(state.me?.avatar)}</span>
            <strong>Your profile</strong>
            <span className="muted">{state.me?.displayName || state.me?.name || "Set a name"} ›</span>
          </button>
          <button className="glass nav-row" type="button" onClick={() => setModal({ kind: "servers" })}>
            <UkFlag small />
            <strong>Location</strong>
            <span className="muted">London · {state.servers[0]?.pingMs != null ? `${state.servers[0].pingMs} ms` : "—"} ›</span>
          </button>
          <div className="glass gblock">
            <strong>Reaper colour</strong>
            <div className="themes">
              {THEMES.map((theme) => (
                <button key={theme.id} type="button" className={state.theme === theme.id ? "theme on" : "theme"} onClick={() => void command("theme", { theme: theme.id })} aria-pressed={state.theme === theme.id}>
                  <i style={{ background: `linear-gradient(135deg, ${theme.a}, ${theme.b})` }} />
                  {theme.label}
                </button>
              ))}
            </div>
          </div>
          <Toggle title="Connect when GhostVPN opens" body="Auto-connect on launch." on={state.connectOnLaunch} onChange={(value) => void command("launch", { enabled: value })} />
          <Toggle title="Start with Windows" body="Open GhostVPN when you sign in." on={state.startOnBoot} onChange={(value) => void window.ghost?.setStartOnBoot(value)} />
          <Toggle title="Reconnect alerts" body="Notify me when the tunnel drops and when it's back." on={state.dropAlerts} onChange={(value) => void command("dropAlerts", { enabled: value })} />
          <Toggle title="Gaming mode" body="Smaller packets for steadier game ping." on={state.gamingMode} onChange={(value) => void command("gaming", { enabled: value })} />
          <Toggle title="Speed boost" body={`Tunes packet size for your network (now ${state.mtu}) and keeps the path warm.`} on={state.speedBoost} onChange={(value) => void command("boost", { enabled: value })} />
          <Toggle title="Gaming ping overlay" body="A tiny always-on-top ping window over your games. Drag it anywhere." on={state.overlay} onChange={(value) => void command("overlay", { enabled: value })} />
          <button className="glass nav-row" type="button" onClick={() => setModal({ kind: "schedule" })}>
            <strong>Schedule</strong>
            <span className="muted">{state.schedule.on ? `On ${hhmm(state.schedule.start)} · off ${hhmm(state.schedule.end)}` : "Off"} ›</span>
          </button>
          <button className="glass nav-row" type="button" onClick={() => setModal({ kind: "split" })}>
            <strong>Split tunnelling</strong>
            <span className="muted">{state.splitExcludes.length ? `${state.splitExcludes.length} bypass the VPN` : "Everything protected"} ›</span>
          </button>
        </div>
        <div>
          <Toggle title="Kill switch" body="Block internet if the tunnel drops." on={state.killSwitch} onChange={(value) => void window.ghost?.setKillSwitch(value)} />
          <Toggle title="Ghost Mode" body="Ad blocking and kill switch together." on={state.ghostMode} onChange={(value) => void command("ghost", { enabled: value })} />
          <Toggle title="Block ads and trackers" body="Filter at the London server's DNS." on={state.adBlock} onChange={(value) => void command("adblock", { enabled: value })} />
          <button className="glass nav-row" type="button" onClick={() => setModal({ kind: "dns" })}>
            <strong>DNS & family filters</strong>
            <span className="muted">{dnsLabel(state)} ›</span>
          </button>
          <button className="glass nav-row" type="button" onClick={() => setModal({ kind: "achievements" })}>
            <strong>Achievements</strong>
            <span className="muted">{state.achievements.length} of {ACHIEVEMENTS.length} ›</span>
          </button>
          <button className="glass nav-row" type="button" onClick={() => setModal({ kind: "backup" })}>
            <strong>Backup & restore</strong>
            <span className="muted">Save or load settings ›</span>
          </button>
          <div className="glass gblock">
            <strong>App lock</strong>
            <small className="muted">{state.lockEnabled ? `PIN${state.helloAvailable ? " or Windows Hello" : ""} needed for Settings and Admin.` : "Ask for a PIN before Settings and Admin."}</small>
            {state.lockEnabled ? (
              <div className="trusted">
                <button className="mini" type="button" onClick={() => void safe("relock", {}, "Locked")}>Lock now</button>
                <button className="mini" type="button" onClick={() => void safe("lockClear", {}, "App lock off")}>Turn off</button>
              </div>
            ) : (
              <div className="trusted">
                <input inputMode="numeric" maxLength={8} placeholder="New PIN (4–8 digits)" value={pin} onChange={(event) => setPin(event.target.value.replace(/\D/g, ""))} aria-label="New PIN" />
                <button className="mini" type="button" disabled={pin.length < 4} onClick={() => void safe("lockSet", { pin }, "App lock on").then(() => setPin(""))}>Set PIN</button>
              </div>
            )}
          </div>
          <div className="glass gblock">
            <strong>Trusted networks</strong>
            <small className="muted">GhostVPN will not connect by itself on these Wi-Fi networks. Empty by default: it connects everywhere.</small>
            {state.trustedNetworks.map((item) => (
              <div className="trusted" key={item}><span>{item}</span><button className="mini" type="button" onClick={() => void command("untrust", { name: item })}>Remove</button></div>
            ))}
            <div className="trusted">
              <input placeholder={state.networkName || "Network name"} value={network} onChange={(event) => setNetwork(event.target.value)} aria-label="Network name" />
              <button className="mini" type="button" onClick={() => void command("trust", { name: network }).then(() => setNetwork(""))}>Add</button>
            </div>
          </div>
          <div className="glass gblock">
            <strong>Data alert</strong>
            <div className="chips">
              {[10, 25, 50, 100].map((gb) => (
                <button key={gb} type="button" className={state.dataAlertGb === gb ? "chip on" : "chip"} onClick={() => void command("alert", { gb })}>{gb} GB</button>
              ))}
            </div>
          </div>
          <div className="glass gblock">
            <div className="row-between">
              <span>
                <strong>Updates</strong><br />
                <small className="muted">
                  {u.checking ? "Checking GitHub…" : u.progress !== null ? (u.progress >= 1 ? "Starting the installer…" : `Downloading ${Math.round(u.progress * 100)}%`) : u.latest ? `Version ${u.latest} is ready` : u.error ? u.error : u.upToDate ? `You're on the latest (${state.version})` : `Version ${state.version}`}
                </small>
              </span>
              {u.latest && u.progress === null ? (
                <button className="primary small-btn" type="button" onClick={() => void command("updateInstall")}>Update</button>
              ) : (
                <button className="mini" type="button" disabled={u.checking || u.progress !== null} onClick={() => void command("updateCheck")}>Check</button>
              )}
            </div>
            {u.progress !== null ? <span className="bar"><i style={{ width: `${u.progress * 100}%` }} /></span> : null}
          </div>
          <p className="muted small about">GhostVPN {state.version} · {state.phase === "connected" && state.leak.ipHidden !== false ? "IP Hidden" : "IP Visible"}</p>
        </div>
      </div>
    </div>
  );
}

// ------------------------------------------------------------------ modals

function ModalHost({ modal, close, props }: { modal: NonNullable<Modal>; close: () => void; props: ScreenProps }): ReactElement {
  useEffect(() => {
    const onKey = (event: KeyboardEvent): void => {
      if (event.key === "Escape") close();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [close]);
  return (
    <div className="scrim" onClick={close}>
      <div className="glass sheet" role="dialog" aria-modal="true" onClick={(event) => event.stopPropagation()}>
        {modal.kind === "servers" ? <Servers {...props} close={close} /> : null}
        {modal.kind === "split" ? <Split {...props} close={close} /> : null}
        {modal.kind === "profile" ? <Profile {...props} close={close} /> : null}
        {modal.kind === "peer" ? <PeerEdit {...props} id={modal.id} close={close} /> : null}
        {modal.kind === "lock" ? <Lock {...props} then={modal.then} close={close} /> : null}
        {modal.kind === "dns" ? <DnsModal {...props} close={close} /> : null}
        {modal.kind === "schedule" ? <ScheduleModal {...props} close={close} /> : null}
        {modal.kind === "backup" ? <BackupModal {...props} close={close} /> : null}
        {modal.kind === "achievements" ? <AchievementsModal {...props} close={close} /> : null}
        {modal.kind === "link" ? <LinkModal {...props} close={close} /> : null}
        {modal.kind === "wifi" ? <WifiModal {...props} close={close} /> : null}
        {modal.kind === "breach" ? <BreachModal {...props} close={close} /> : null}
        {modal.kind === "qr" ? <QrModal {...props} close={close} /> : null}
        {modal.kind === "boost" ? <BoostModal {...props} close={close} /> : null}
      </div>
    </div>
  );
}

function Servers({ state, command, close }: ScreenProps & { close: () => void }): ReactElement {
  useEffect(() => {
    void command("pingServers");
  }, []);
  return (
    <>
      <h2>Locations</h2>
      <p className="muted">Live ping from this PC.</p>
      {state.servers.map((server) => {
        const q = qualityOf(server.pingMs, false);
        return (
          <button key={server.id} type="button" className={state.serverId === server.id ? "glass server on" : "glass server"} onClick={() => void command("selectServer", { id: server.id }).then(close)}>
            <UkFlag small />
            <span><strong>{server.name}</strong><small>{server.location}</small></span>
            <span className="loc-right"><QualityBars bars={q.bars} /><b>{server.checking ? "…" : server.pingMs != null ? `${server.pingMs} ms` : "—"}</b></span>
          </button>
        );
      })}
      <div className="glass gblock">
        <strong>More locations coming</strong>
        <small className="muted">GhostVPN runs on its own private servers. New cities appear here automatically when they're added.</small>
      </div>
      <div className="buttons"><button className="ghost-btn" type="button" onClick={() => void command("pingServers")}>Ping again</button><button className="primary" type="button" onClick={close}>Done</button></div>
    </>
  );
}

function Split({ state, safe, close }: ScreenProps & { close: () => void }): ReactElement {
  const [items, setItems] = useState<string[]>(state.splitExcludes);
  const [text, setText] = useState("");
  const add = (): void => {
    const value = text.trim().toLowerCase();
    if (!value) return;
    if (!/^(\d+\.\d+\.\d+\.\d+(\/\d{1,2})?|[a-z0-9.-]+\.[a-z]{2,})$/.test(value)) return;
    setItems((list) => [...new Set([...list, value])]);
    setText("");
  };
  return (
    <>
      <h2>Split tunnelling</h2>
      <p className="muted">Addresses and sites listed here skip the VPN and use your normal connection, for example your home network (192.168.0.0/16), a printer, or a site that blocks VPNs. Sites are looked up when you connect. Windows' WireGuard can't split by app, so this works by address.</p>
      <div className="trusted">
        <input placeholder="192.168.0.0/16, 8.8.8.8 or bbc.co.uk" value={text} onChange={(event) => setText(event.target.value)} onKeyDown={(event) => event.key === "Enter" && add()} aria-label="Address or site to exclude" />
        <button className="mini" type="button" onClick={add}>Add</button>
      </div>
      <div className="excludes">
        {items.length === 0 ? <p className="muted small">Nothing excluded. Everything goes through London.</p> : null}
        {items.map((item) => (
          <div className="trusted" key={item}><span>{item}</span><button className="mini" type="button" onClick={() => setItems((list) => list.filter((x) => x !== item))}>Remove</button></div>
        ))}
      </div>
      {state.killSwitch && items.length ? <p className="muted small">With the kill switch on, excluded addresses are blocked rather than sent outside the tunnel.</p> : null}
      <div className="buttons">
        <button className="ghost-btn" type="button" onClick={close}>Cancel</button>
        <button className="primary" type="button" onClick={() => void safe("split", { excludes: items }, state.phase === "connected" ? "Applied and reconnected" : "Saved").then(close)}>Save</button>
      </div>
    </>
  );
}

function AvatarPicker({ value, onPick }: { value: string; onPick: (id: string) => void }): ReactElement {
  return (
    <div className="avatars">
      {AVATARS.map(([id, glyph]) => (
        <button key={id} type="button" className={value === id ? "avatar pick on" : "avatar pick"} onClick={() => onPick(id)} aria-label={id} aria-pressed={value === id}>{glyph}</button>
      ))}
    </div>
  );
}

function Profile({ state, safe, close }: ScreenProps & { close: () => void }): ReactElement {
  const [name, setName] = useState(state.me?.displayName || "");
  const [avatar, setAvatar] = useState(state.me?.avatar || "ghost");
  return (
    <>
      <h2>Your profile</h2>
      <p className="muted">How this PC shows up to the admin.</p>
      <div className="trusted"><span className="avatar big">{emoji(avatar)}</span><input placeholder="Your name" value={name} maxLength={32} onChange={(event) => setName(event.target.value)} aria-label="Your name" /></div>
      <AvatarPicker value={avatar} onPick={setAvatar} />
      <div className="buttons">
        <button className="ghost-btn" type="button" onClick={close}>Cancel</button>
        <button className="primary" type="button" disabled={!name.trim()} onClick={() => void safe("saveProfile", { displayName: name.trim(), avatar }, "Profile saved").then((ok) => ok && close())}>Save</button>
      </div>
    </>
  );
}

function PeerEdit({ peers, id, safe, loadPeers, close }: ScreenProps & { id: string; close: () => void }): ReactElement {
  const peer = peers.find((item) => item.clientId === id);
  const [name, setName] = useState(peer?.displayName || peer?.name || "");
  const [avatar, setAvatar] = useState(peer?.avatar || "ghost");
  const [cap, setCap] = useState(peer?.capGb || 0);
  const [admin, setAdmin] = useState(Boolean(peer?.admin));
  if (!peer) return <p className="muted">That device has gone.</p>;
  return (
    <>
      <h2>{peer.displayName || peer.name}</h2>
      <p className="muted">Device “{peer.name}” · {formatBytes(peer.monthBytes ?? 0)} this month</p>
      <div className="trusted"><span className="avatar big">{emoji(avatar)}</span><input value={name} maxLength={32} onChange={(event) => setName(event.target.value)} aria-label="Name" /></div>
      <AvatarPicker value={avatar} onPick={setAvatar} />
      <strong className="label">Monthly data cap</strong>
      <div className="chips">
        {[0, 5, 10, 25, 50, 100].map((gb) => (
          <button key={gb} type="button" className={cap === gb ? "chip on" : "chip"} onClick={() => setCap(gb)}>{gb === 0 ? "No cap" : `${gb} GB`}</button>
        ))}
      </div>
      <small className="muted">At the cap the server pauses their tunnel until next month, or until you raise it.</small>
      {!peer.you ? <Toggle title="Admin" body="Can manage friends from GhostVPN with no token." on={admin} onChange={setAdmin} /> : null}
      {!peer.you ? (
        <>
          <strong className="label">Controls</strong>
          <small className={isOnline(peer) ? "muted on-text" : "muted"}>{[isOnline(peer) ? "Online now" : "Offline", peer.address, peer.banned ? "Banned" : peer.paused ? "Disconnected by you" : ""].filter(Boolean).join(" · ")}</small>
          <div className="buttons">
            <button className="ghost-btn" type="button" onClick={() => void safe("peerAction", { id, action: peer.paused ? "resume" : "disconnect" }, peer.paused ? "Resumed" : "Disconnected").then(loadPeers)}>{peer.paused ? "Resume" : "Disconnect"}</button>
            <button className="ghost-btn" type="button" onClick={() => void safe("peerAction", { id, action: peer.banned ? "unban" : "ban" }, peer.banned ? "Unbanned" : "Banned").then(loadPeers)}>{peer.banned ? "Unban" : "Ban"}</button>
            <button className="ghost-btn" type="button" onClick={() => void safe("kick", { id }, "Removed. They can rejoin with the app.").then(loadPeers).then(close)}>Remove</button>
          </div>
        </>
      ) : null}
      <div className="buttons">
        <button className="ghost-btn" type="button" onClick={close}>Cancel</button>
        <button
          className="primary"
          type="button"
          onClick={() => {
            const body: Record<string, unknown> = { id };
            if (name.trim() && name.trim() !== (peer.displayName || "")) body.displayName = name.trim();
            if (avatar !== peer.avatar) body.avatar = avatar;
            if (cap !== (peer.capGb || 0)) body.capGb = cap;
            if (admin !== Boolean(peer.admin)) body.admin = admin;
            void safe("editPeer", body, "Saved").then(loadPeers).then(close);
          }}
        >
          Save
        </button>
      </div>
    </>
  );
}

function Lock({ state, safe, go, then, close }: ScreenProps & { then: Screen; close: () => void }): ReactElement {
  const [pin, setPin] = useState("");
  const done = (ok: boolean): void => {
    if (ok) {
      close();
      go(then, true);
    }
  };
  return (
    <div className="lock">
      <div className="lock-icon">🔒</div>
      <h2>Locked</h2>
      <p className="muted">Enter your GhostVPN PIN to open {then === "admin" ? "Admin" : "Settings"}.</p>
      <input autoFocus type="password" inputMode="numeric" maxLength={8} value={pin} onChange={(event) => setPin(event.target.value.replace(/\D/g, ""))} onKeyDown={(event) => event.key === "Enter" && void safe("unlock", { pin }).then(done)} aria-label="PIN" />
      <div className="buttons">
        {state.helloAvailable ? <button className="ghost-btn" type="button" onClick={() => void safe("hello").then(done)}>Windows Hello</button> : null}
        <button className="primary" type="button" disabled={pin.length < 4} onClick={() => void safe("unlock", { pin }).then(done)}>Unlock</button>
      </div>
    </div>
  );
}

// ------------------------------------------------------------------ pieces

function CheckTile({ title, on, onClick }: { title: string; on: boolean; onClick: () => void }): ReactElement {
  return (
    <button className="glass check-tile" type="button" onClick={onClick} aria-pressed={on}>
      <span><strong>{title}</strong><small>{on ? "On" : "Off"}</small></span>
      <i className={on ? "tick on" : "tick"}>✓</i>
    </button>
  );
}

function Check({ ok, label }: { ok: boolean | null; label: string }): ReactElement {
  return (
    <span className={ok === true ? "check ok" : ok === false ? "check bad" : "check"}>
      <i>{ok === false ? "!" : "✓"}</i>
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
      <span><strong>{title}</strong><small>{body}</small></span>
      <i className={on ? "switch on" : "switch"} />
    </button>
  );
}

function QualityBars({ bars }: { bars: number }): ReactElement {
  return (
    <span className="qbars" aria-label={`${bars} of 4 bars`}>
      {[0, 1, 2, 3].map((i) => <i key={i} className={i < bars ? "on" : ""} style={{ height: `${35 + i * 22}%` }} />)}
    </span>
  );
}

function Bars({ values, labels, every }: { values: number[]; labels: string[]; every: number }): ReactElement {
  const max = Math.max(1, ...values);
  return (
    <div className="bars">
      <div className="bars-row">
        {values.map((v, i) => <i key={i} className={v > 0 ? "" : "zero"} style={{ height: `${v > 0 ? Math.max(4, (v / max) * 100) : 4}%` }} title={String(v)} />)}
      </div>
      <div className="bars-labels">{labels.map((label, i) => <span key={i}>{i % every === 0 ? label : ""}</span>)}</div>
    </div>
  );
}

function Waves({ values }: { values: number[] }): ReactElement {
  const w = 300;
  const h = 96;
  const data = values.length > 1 ? values : [];
  const max = Math.max(1, ...data);
  const points = data.map((v, i) => [(i / (data.length - 1)) * w, h - 8 - (v / max) * (h - 20)]);
  const line = points.map(([x, y], i) => (i === 0 ? `M${x},${y}` : `L${x},${y}`)).join(" ");
  const back = points.map(([x, y], i) => `${i === 0 ? "M" : "L"}${x},${Math.min(h, y + 14 + Math.sin(i) * 6)}`).join(" ");
  return (
    <svg className="waves" viewBox={`0 0 ${w} ${h}`} preserveAspectRatio="none">
      <defs>
        <linearGradient id="wv1" x1="0" y1="0" x2="1" y2="0">
          <stop offset="0" style={{ stopColor: "var(--mint)" }} stopOpacity="0.9" />
          <stop offset="1" style={{ stopColor: "var(--violet)" }} stopOpacity="0.9" />
        </linearGradient>
        <linearGradient id="wv2" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0" style={{ stopColor: "var(--violet)" }} stopOpacity="0.55" />
          <stop offset="1" style={{ stopColor: "var(--violet)" }} stopOpacity="0.05" />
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

function UkFlag({ small }: { small?: boolean }): ReactElement {
  return (
    <svg className={small ? "flag small" : "flag"} viewBox="0 0 60 60" aria-label="United Kingdom">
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
function IconBars(): ReactElement { return <svg {...icon}><path d="M6 20V11M12 20V5M18 20v-6" /></svg>; }
function IconPlus(): ReactElement { return <svg {...icon}><circle cx="12" cy="8" r="4" /><path d="M4 21c1.5-4 4.5-6 8-6s6.5 2 8 6" /></svg>; }
function IconCrown(): ReactElement { return <svg {...icon}><path d="M3 8l4.5 4L12 5l4.5 7L21 8l-2 10H5z" /></svg>; }
function IconGear(): ReactElement { return <svg {...icon}><circle cx="12" cy="12" r="3" /><path d="M19.4 15a1.7 1.7 0 00.3 1.8l.1.1a2 2 0 11-2.8 2.8l-.1-.1a1.7 1.7 0 00-1.8-.3 1.7 1.7 0 00-1 1.5V21a2 2 0 11-4 0v-.1a1.7 1.7 0 00-1.1-1.5 1.7 1.7 0 00-1.8.3l-.1.1a2 2 0 11-2.8-2.8l.1-.1a1.7 1.7 0 00.3-1.8 1.7 1.7 0 00-1.5-1H3a2 2 0 110-4h.1a1.7 1.7 0 001.5-1.1 1.7 1.7 0 00-.3-1.8l-.1-.1a2 2 0 112.8-2.8l.1.1a1.7 1.7 0 001.8.3H9a1.7 1.7 0 001-1.5V3a2 2 0 114 0v.1a1.7 1.7 0 001 1.5 1.7 1.7 0 001.8-.3l.1-.1a2 2 0 112.8 2.8l-.1.1a1.7 1.7 0 00-.3 1.8V9a1.7 1.7 0 001.5 1H21a2 2 0 110 4h-.1a1.7 1.7 0 00-1.5 1z" /></svg>; }
function IconWrench(): ReactElement { return <svg {...icon}><path d="M14.7 6.3a4 4 0 005 5l-1.6 1.6-2-.4-7.9 7.9a1.8 1.8 0 01-2.6-2.6l7.9-7.9-.4-2z" /><path d="M16.5 3.8a4 4 0 00-3.6 5.3" /></svg>; }

// ------------------------------------------------------------------ helpers

function screenFor(preview: string | null): Screen {
  if (preview === "admin" || preview === "invite" || preview === "settings" || preview === "stats" || preview === "tools") return preview;
  if (preview?.startsWith("tools-")) return "tools";
  if (preview === "peer" || preview === "peer-paused") return "admin";
  if (preview === "split" || preview === "profile" || preview === "update" || preview === "dns" || preview === "schedule" || preview === "backup" || preview === "achievements") return "settings";
  return "home";
}

function modalFor(preview: string | null): Modal {
  if (preview === "servers") return { kind: "servers" };
  if (preview === "split") return { kind: "split" };
  if (preview === "profile") return { kind: "profile" };
  if (preview === "peer") return { kind: "peer", id: "7" };
  if (preview === "lock") return { kind: "lock", then: "settings" };
  if (preview === "dns" || preview === "schedule" || preview === "backup" || preview === "achievements") return { kind: preview };
  if (preview === "tools-link") return { kind: "link" };
  if (preview === "tools-wifi") return { kind: "wifi" };
  if (preview === "tools-breach") return { kind: "breach" };
  if (preview === "tools-boost") return { kind: "boost" };
  if (preview === "peer-paused") return { kind: "peer", id: "9" };
  return null;
}

function qualityOf(ping: number | null, reconnecting: boolean): { label: string; bars: number } {
  if (reconnecting) return { label: "Poor", bars: 1 };
  if (ping === null) return { label: "Checking", bars: 0 };
  if (ping < 60) return { label: "Excellent", bars: 4 };
  if (ping < 120) return { label: "Good", bars: 3 };
  if (ping < 220) return { label: "Fair", bars: 2 };
  return { label: "Poor", bars: 1 };
}

function monthName(key: string): string {
  return ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"][Number(key.slice(-2)) - 1] ?? key;
}

function isOnline(peer: PeerRow): boolean {
  if (typeof peer.online === "boolean") return peer.online;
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

export type { ReactNode };

// ------------------------------------------------------------------ 1.6

function MapCard({ state }: { state: AppState }): ReactElement {
  const on = state.phase === "connected";
  const home = state.home;
  const km = home ? distanceKm(home.lat, home.lon, SERVER.lat, SERVER.lon) : null;
  const frozen = new URLSearchParams(window.location.search).get("preview") && !new URLSearchParams(window.location.search).get("anim") ? 1.3 : undefined;
  return (
    <div className="glass map-card">
      <Globe home={home} connected={on} size={150} frozen={frozen} />
      <div className="map-side">
        <span className="card-title">Live map</span>
        <span className={on ? "on-text" : "muted"}>{on ? "Route live" : "Standing by"}</span>
        <strong>{home?.city || "You"} <i className="arrow">→</i> London</strong>
        <small className="muted">{[km !== null ? `${km} km` : null, on && state.pingMs !== null ? `${state.pingMs} ms` : null].filter(Boolean).join(" · ") || "—"}</small>
      </div>
    </div>
  );
}

function GhostApps({ command }: { command: ScreenProps["command"] }): ReactElement {
  // Real logos, bundled. Each URL is linked from the GhostApps hub (ghostapps.org).
  const apps: Array<[string, string, string, string]> = [
    ["GhostFlix", "Films & shows", "https://ghostflix.uk", flixLogo],
    ["GhostGames", "Play in your browser", "https://ghostgames.app/ghostgames/", gamesLogo],
    ["GhostChat", "AI chat for any site", "https://ghostchat.pro", chatLogo],
    ["GhostApps", "The whole Ghostverse", "https://ghostapps.org", hubLogo],
  ];
  return (
    <div className="ghost-apps">
      {apps.map(([title, body, url, logo]) => (
        <button key={title} className="glass ghost-app press" type="button" onClick={() => void command("open", { url })}>
          <img className="app-logo" src={logo} alt="" width={40} height={40} />
          <span><strong>{title}</strong><small>{body}</small></span>
        </button>
      ))}
    </div>
  );
}

function dnsLabel(state: AppState): string {
  const base = ({ ghost: "GhostDNS", cloudflare: "Cloudflare", quad9: "Quad9", google: "Google", custom: "Custom" } as Record<string, string>)[state.dnsMode] ?? "GhostDNS";
  return state.filters.family ? `${base} · family filter` : state.filters.safeSearch ? `${base} · SafeSearch` : base;
}

function DnsModal({ state, safe, close }: ScreenProps & { close: () => void }): ReactElement {
  const [custom, setCustom] = useState(state.customDns);
  const [family, setFamily] = useState(state.filters.family);
  const [safeSearch, setSafeSearch] = useState(state.filters.safeSearch);
  const [malware, setMalware] = useState(state.filters.malware);
  const options: Array<[DnsMode, string, string]> = [
    ["ghost", "GhostDNS", "Your London server: blocks ads and trackers, runs the filters below"],
    ["cloudflare", "Cloudflare", "1.1.1.1 · fast, no filtering"],
    ["quad9", "Quad9", "9.9.9.9 · blocks known malware domains"],
    ["google", "Google", "8.8.8.8 · no filtering"],
    ["custom", "Custom", "Your own DNS server"],
  ];
  return (
    <>
      <h2>DNS & family filters</h2>
      <p className="muted">Who answers your lookups inside the tunnel.</p>
      <div className="dns-list">
        {options.map(([id, title, body]) => (
          <button key={id} type="button" className={state.dnsMode === id ? "glass dns-row on" : "glass dns-row"} onClick={() => void safe("dns", { mode: id, custom })} aria-pressed={state.dnsMode === id}>
            <span><strong>{title}</strong><small>{body}</small></span>
            {state.dnsMode === id ? <i className="tick on">✓</i> : null}
          </button>
        ))}
      </div>
      {state.dnsMode === "custom" ? (
        <div className="trusted">
          <input value={custom} placeholder="e.g. 94.140.14.14" onChange={(event) => setCustom(event.target.value)} aria-label="Custom DNS" />
          <button className="mini" type="button" disabled={!custom.split(/[\s,]+/).some(isIpv4)} onClick={() => void safe("dns", { mode: "custom", custom }, "DNS saved")}>Use</button>
        </div>
      ) : null}
      <strong className="label">Family filters (GhostDNS)</strong>
      <Toggle title="Family filter" body="Blocks adult sites and forces SafeSearch on Google, Bing, DuckDuckGo and YouTube." on={family} onChange={setFamily} />
      <Toggle title="SafeSearch only" body="Safe results without blocking sites." on={safeSearch || family} onChange={setSafeSearch} />
      <Toggle title="Malware & phishing protection" body="Blocks known dangerous sites." on={malware} onChange={setMalware} />
      <div className="buttons">
        <button className="ghost-btn" type="button" onClick={close}>Close</button>
        <button className="primary" type="button" onClick={() => void safe("filters", { family, safeSearch, malware }, "Filters saved on the server").then((ok) => ok && close())}>Save filters</button>
      </div>
      <small className="muted">Filters apply to this device only, on the server's AdGuard.</small>
    </>
  );
}

function ScheduleModal({ state, safe, close }: ScreenProps & { close: () => void }): ReactElement {
  const [start, setStart] = useState(state.schedule.start);
  const [end, setEnd] = useState(state.schedule.end);
  const step = (value: number, delta: number): number => (((value + delta) % 1440) + 1440) % 1440;
  const row = (label: string, value: number, set: (v: number) => void): ReactElement => (
    <div className="glass time-row">
      <strong>{label}</strong>
      <button className="mini" type="button" onClick={() => set(step(value, -30))} aria-label={`${label} earlier`}>−</button>
      <b className="time">{hhmm(value)}</b>
      <button className="mini" type="button" onClick={() => set(step(value, 30))} aria-label={`${label} later`}>+</button>
    </div>
  );
  return (
    <>
      <h2>Schedule</h2>
      <p className="muted">GhostVPN connects and disconnects at these times every day while it's running (it starts with Windows if you turn that on).</p>
      {row("Connect at", start, setStart)}
      {row("Disconnect at", end, setEnd)}
      <div className="buttons">
        {state.schedule.on ? <button className="ghost-btn" type="button" onClick={() => void safe("schedule", { on: false, start, end }, "Schedule off").then(close)}>Turn off</button> : <button className="ghost-btn" type="button" onClick={close}>Cancel</button>}
        <button className="primary" type="button" onClick={() => void safe("schedule", { on: true, start, end }, "Schedule saved").then(close)}>Save schedule</button>
      </div>
    </>
  );
}

function BackupModal({ command, flash, close }: ScreenProps & { close: () => void }): ReactElement {
  const [includeKey, setIncludeKey] = useState(false);
  return (
    <>
      <h2>Backup & restore</h2>
      <p className="muted">Save your settings to a file, or load them back on this or another PC.</p>
      <Toggle title="Include this PC's key" body="Lets a reinstall keep this device's name, admin rights and caps. Keep that file private." on={includeKey} onChange={setIncludeKey} />
      <div className="buttons">
        <button className="ghost-btn" type="button" onClick={() => void command<{ restored: boolean }>("backupLoad").then((r) => { if (r?.restored) { flash("Settings restored"); close(); } }).catch((e: Error) => flash(cleanError(e.message)))}>Restore…</button>
        <button className="primary" type="button" onClick={() => void command<{ saved: string | null }>("backupSave", { includeKey }).then((r) => { if (r?.saved) { flash("Backup saved"); close(); } })}>Save backup…</button>
      </div>
      <small className="muted">Saved: theme, toggles, split tunnelling, DNS, schedule, history and achievements. Never the admin token or your PIN.</small>
    </>
  );
}

function AchievementsModal({ state }: ScreenProps & { close: () => void }): ReactElement {
  return (
    <>
      <h2>Achievements</h2>
      <p className="muted">{state.achievements.length} of {ACHIEVEMENTS.length} unlocked</p>
      <div className="badges">
        {ACHIEVEMENTS.map((a) => {
          const got = state.achievements.includes(a.id);
          return (
            <div key={a.id} className={got ? "glass badge-tile got" : "glass badge-tile"} aria-label={`${a.title}, ${got ? "unlocked" : "locked"}`}>
              <span className="badge-emoji">{got ? a.emoji : "🔒"}</span>
              <strong>{a.title}</strong>
              <small>{a.body}</small>
            </div>
          );
        })}
      </div>
    </>
  );
}


function Tools({ setModal }: ScreenProps): ReactElement {
  const cards: Array<[string, string, string, Modal]> = [
    ["QR scanner", "Open an image of a QR code. We check the link before it opens.", "▢", { kind: "qr" }],
    ["Link checker", "Paste a link. Local checks plus the public OpenPhish list.", "🔗", { kind: "link" }],
    ["Wi-Fi", "This PC's current Wi-Fi name and security, from Windows.", "⌁", { kind: "wifi" }],
    ["Breach alerts", "Check a password or email against free, keyless leak lists.", "✉", { kind: "breach" }],
    ["Game booster", "High-performance power plan, gaming mode and the ping overlay. Reversible.", "▶", { kind: "boost" }],
  ];
  return (
    <>
      <h1 className="page-title">Tools</h1>
      <p className="muted">Checks and boosts that stay on this PC. No paid services.</p>
      <p className="muted">Not in the app yet: private browser, chat, cloud, email aliases, virtual numbers, vault, call blocker and the cyber toolkit.</p>
      <div className="tool-grid">
        {cards.map(([title, body, mark, modal]) => (
          <button key={title} type="button" className="glass tool-card" onClick={() => setModal(modal)}>
            <span className="tool-mark">{mark}</span>
            <span>
              <strong>{title}</strong>
              <small>{body}</small>
            </span>
          </button>
        ))}
      </div>
      <p className="faint">A permission scanner is on the Android app, where Android can list granted permissions. Windows does not expose that in the same way.</p>
    </>
  );
}

function riskColor(risk: Risk): string {
  return risk === "danger" ? "var(--warn, #ff7a7a)" : risk === "caution" ? "#ffc46b" : risk === "safe" ? "var(--mint)" : "var(--mute)";
}

function LinkModal({ command, flash, close }: ScreenProps & { close: () => void }): ReactElement {
  const preview = new URLSearchParams(location.search).get("preview");
  const sample: Verdict | null = preview ? {
    url: "http://185.22.4.10/login", host: "185.22.4.10", risk: "danger", title: "Don't open this",
    reasons: ["The host is a raw IP address, which phishing kits often use.", "A sign-in page served over plain HTTP."],
    sources: ["Heuristics", "OpenPhish"],
  } : null;
  const [url, setUrl] = useState(sample?.url ?? "");
  const [busy, setBusy] = useState(false);
  const [verdict, setVerdict] = useState<Verdict | null>(sample);
  async function run(target = url) {
    setBusy(true);
    try {
      const result = await command<Verdict>("linkCheck", { url: target });
      if (result) setVerdict(result);
    } catch (error) {
      flash(error instanceof Error ? error.message : "The check didn't finish.");
    } finally { setBusy(false); }
  }
  async function open() {
    if (!verdict) return;
    try {
      const result = await command<Verdict>("openChecked", { url: verdict.url });
      if (result?.risk === "danger") { setVerdict(result); flash("That link looks unsafe, so it wasn't opened."); return; }
      close();
    } catch (error) { flash(error instanceof Error ? error.message : "Couldn't open that."); }
  }
  return (
    <>
      <h2>Link checker</h2>
      <p className="muted">Local heuristics plus the public OpenPhish phishing feed. No API key.</p>
      <input className="field" value={url} onChange={(e) => setUrl(e.target.value)} placeholder="https://…" />
      <div className="row-actions">
        <button className="primary" type="button" disabled={!url.trim() || busy} onClick={() => void run()}>{busy ? "Checking…" : "Check"}</button>
      </div>
      {verdict ? (
        <div className={`verdict ${verdict.risk}`}>
          <strong style={{ color: riskColor(verdict.risk) }}>{verdict.title}</strong>
          <small>{verdict.host || verdict.url}</small>
          <ul>{verdict.reasons.map((r) => <li key={r}>{r}</li>)}</ul>
          <small className="faint">{verdict.sources.join(" · ")}</small>
          {verdict.risk !== "danger" && verdict.url.startsWith("http") ? <button className="primary" type="button" onClick={() => void open()}>Open</button> : null}
          {verdict.risk === "danger" ? <p className="warn">Opening is blocked because this looks unsafe.</p> : null}
        </div>
      ) : null}
    </>
  );
}

function WifiModal({ command }: ScreenProps & { close: () => void }): ReactElement {
  const preview = new URLSearchParams(location.search).get("preview");
  const [info, setInfo] = useState<{ ssid: string; security: string; risk: string; signal?: string; radio?: string; state?: string } | null>(
    preview ? { ssid: "Coffee Shop WiFi", security: "Open", risk: "Open network — anyone nearby can read your traffic if you're not on the VPN.", signal: "72%", radio: "802.11ax", state: "connected" } : null,
  );
  const [busy, setBusy] = useState(false);
  async function load() {
    setBusy(true);
    try { const row = await command<NonNullable<typeof info>>("wifiInfo"); if (row) setInfo(row); }
    catch { /* preview or error */ }
    finally { setBusy(false); }
  }
  useEffect(() => { if (!preview) void load(); }, [preview]);
  return (
    <>
      <h2>Wi-Fi</h2>
      <p className="muted">Current network details from Windows. Nearby network lists need extra location consent on recent Windows builds, so this shows the network you're on.</p>
      {info ? (
        <div className="glass wifi-card">
          <strong>{info.ssid}</strong>
          <span className={/open|wep/i.test(info.security) ? "warn" : ""}>{info.security}</span>
          <p>{info.risk}</p>
          <small className="faint">{[info.state, info.signal, info.radio].filter(Boolean).join(" · ")}</small>
        </div>
      ) : <p className="muted">{busy ? "Reading this network…" : "No details yet."}</p>}
      <div className="row-actions"><button className="ghost-btn" type="button" disabled={busy} onClick={() => void load()}>Refresh</button></div>
    </>
  );
}

function BreachModal({ command, flash }: ScreenProps & { close: () => void }): ReactElement {
  const preview = new URLSearchParams(location.search).get("preview");
  const [password, setPassword] = useState("");
  const [email, setEmail] = useState(preview ? "alex@example.com" : "");
  const [pwned, setPwned] = useState<number | null>(preview ? 240211 : null);
  const [breaches, setBreaches] = useState<string[] | null>(preview ? ["Adobe", "LinkedIn", "Dropbox"] : null);
  const [busy, setBusy] = useState(false);
  async function checkPassword() {
    setBusy(true);
    try { const r = await command<{ count: number }>("pwnedPassword", { password }); setPwned(r?.count ?? 0); }
    catch (error) { flash(error instanceof Error ? error.message : "The password check didn't finish."); }
    finally { setBusy(false); }
  }
  async function checkEmail() {
    setBusy(true);
    try { const r = await command<{ breaches: string[] }>("breachEmail", { email }); setBreaches(r?.breaches ?? []); }
    catch (error) { flash(error instanceof Error ? error.message : "The email check didn't finish."); }
    finally { setBusy(false); }
  }
  return (
    <>
      <h2>Breach alerts</h2>
      <p className="muted">Passwords use Have I Been Pwned's k-anonymity range API (only a 5-character hash prefix is sent). Emails use XposedOrNot's free API — the address is sent to them when you check.</p>
      <label className="field-label">Password</label>
      <input className="field" type="password" value={password} onChange={(e) => setPassword(e.target.value)} placeholder="Password to check" />
      <div className="row-actions"><button className="primary" type="button" disabled={!password || busy} onClick={() => void checkPassword()}>Check password</button></div>
      {pwned !== null ? <p className={pwned ? "warn" : "ok"}>{pwned ? `Seen ${pwned.toLocaleString()} times in known leaks. Don't use this password.` : "Not seen in the Pwned Passwords list."}</p> : null}
      <label className="field-label">Email</label>
      <input className="field" value={email} onChange={(e) => setEmail(e.target.value)} placeholder="you@example.com" />
      <div className="row-actions"><button className="primary" type="button" disabled={!email.includes("@") || busy} onClick={() => void checkEmail()}>Check email</button></div>
      {breaches ? <p className={breaches.length ? "warn" : "ok"}>{breaches.length ? `Listed in ${breaches.join(" · ")}.` : "No breaches listed for this address on XposedOrNot."}</p> : null}
    </>
  );
}

function QrModal({ command, flash, close }: ScreenProps & { close: () => void }): ReactElement {
  const [verdict, setVerdict] = useState<Verdict | null>(null);
  async function onFile(file: File) {
    try {
      const jsqr = (await import("jsqr")).default;
      const bmp = await createImageBitmap(file);
      const canvas = document.createElement("canvas");
      canvas.width = bmp.width; canvas.height = bmp.height;
      const ctx = canvas.getContext("2d");
      if (!ctx) return;
      ctx.drawImage(bmp, 0, 0);
      const img = ctx.getImageData(0, 0, canvas.width, canvas.height);
      const code = jsqr(img.data, img.width, img.height);
      if (!code?.data) { flash("No QR code in that image."); return; }
      const result = await command<Verdict>("linkCheck", { url: code.data });
      if (result) setVerdict(result);
    } catch (error) { flash(error instanceof Error ? error.message : "Couldn't read that image."); }
  }
  async function open() {
    if (!verdict || verdict.risk === "danger") return;
    await command("openChecked", { url: verdict.url });
    close();
  }
  return (
    <>
      <h2>QR scanner</h2>
      <p className="muted">Pick an image that contains a QR code. We'll check the link before you open it.</p>
      <input type="file" accept="image/*" onChange={(e) => { const f = e.target.files?.[0]; if (f) void onFile(f); }} />
      {verdict ? (
        <div className={`verdict ${verdict.risk}`}>
          <strong style={{ color: riskColor(verdict.risk) }}>{verdict.title}</strong>
          <small>{verdict.host || verdict.url}</small>
          <ul>{verdict.reasons.map((r) => <li key={r}>{r}</li>)}</ul>
          {verdict.risk !== "danger" ? <button className="primary" type="button" onClick={() => void open()}>Open</button> : <p className="warn">Opening is blocked because this looks unsafe.</p>}
        </div>
      ) : null}
    </>
  );
}

function BoostModal({ command, flash }: ScreenProps & { close: () => void }): ReactElement {
  const preview = new URLSearchParams(location.search).get("preview");
  const [on, setOn] = useState(Boolean(preview));
  async function toggle(next: boolean) {
    try {
      if (next) { await command("boostOn"); setOn(true); flash("High-performance plan on, gaming mode and ping overlay too."); }
      else { await command("boostOff"); setOn(false); flash("Power plan put back."); }
    } catch (error) { flash(error instanceof Error ? error.message : "Couldn't change the power plan."); }
  }
  return (
    <>
      <h2>Game booster</h2>
      <p className="muted">Switches Windows to the High performance power plan, turns on gaming mode (smaller packets) and the always-on-top ping overlay. Turning it off puts the previous power plan back.</p>
      {on ? <p className="ok">Boost is on.</p> : <p className="muted">Boost is off.</p>}
      <div className="row-actions">
        {on
          ? <button className="primary" type="button" onClick={() => void toggle(false)}>Turn boost off</button>
          : <button className="primary" type="button" onClick={() => void toggle(true)}>Turn boost on</button>}
      </div>
    </>
  );
}
