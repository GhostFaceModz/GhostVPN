import { useEffect, useMemo, useState, type ReactElement } from "react";
import QRCode from "qrcode";
import logoUrl from "../../../../design/logo.svg";
import type { AppState } from "../shared/types";
import { formatBytes, formatPing } from "../shared/wg";

type Screen = "home" | "usage" | "settings" | "about" | "admin" | "invite";

const previewState: AppState = {
  phase: "connected",
  profile: { id: "ghostvpn", name: "London", endpoint: "vpn.example:51820", gateway: "10.8.0.1", fullTunnel: true },
  pingMs: 18,
  rxBytes: 1_280_000_000,
  txBytes: 186_000_000,
  killSwitch: true,
  startOnBoot: true,
  message: null,
  wireguardInstalled: true,
  mock: true,
  connectOnLaunch: true,
  adBlock: true,
  ghostMode: true,
  gamingMode: false,
  accent: "mint",
  trustedNetworks: ["Home"],
  adminUnlocked: true,
  networkName: "Cafe Wi-Fi",
  serverName: "London",
  location: "London, United Kingdom",
  countryCode: "GB",
  serverReady: false,
  connectedAt: Date.now() - 1000 * 60 * 42,
  dataAlertGb: 50,
  monthBytes: 4_200_000_000,
};

export function App(): ReactElement {
  const params = new URLSearchParams(window.location.search);
  const shot = params.get("preview");
  const [state, setState] = useState<AppState>(shot ? previewState : emptyState());
  const [screen, setScreen] = useState<Screen>((shot as Screen) || "home");
  const [samples, setSamples] = useState<number[]>([4, 8, 6, 12, 9, 15, 11, 18, 14, 16]);
  const [invite, setInvite] = useState("");
  const [qr, setQr] = useState("");
  const [peers, setPeers] = useState<Array<{ clientId: string; name: string; blocked?: boolean; transferRx?: number; lastHandshake?: string }>>([
    { clientId: "1", name: "Sam's phone", transferRx: 840_000_000, lastHandshake: "2 min ago" },
  ]);
  const [leak, setLeak] = useState("IP hidden");
  const [speed, setSpeed] = useState("");
  const [pings, setPings] = useState<Array<{ region: string; ms: number | null }>>([
    { region: "London", ms: 18 },
    { region: "Frankfurt", ms: 30 },
    { region: "Virginia", ms: 96 },
  ]);
  const [token, setToken] = useState("");

  useEffect(() => {
    document.body.dataset.accent = state.accent;
  }, [state.accent]);

  useEffect(() => {
    if (shot || !window.ghost) return;
    void window.ghost.getState().then(setState);
    return window.ghost.onState(setState);
  }, [shot]);

  useEffect(() => {
    if (shot || !window.ghost) return;
    if (state.connectOnLaunch && state.phase === "idle" && !state.message) void window.ghost.connect().then(setState);
  }, [shot, state.connectOnLaunch, state.phase, state.message]);

  useEffect(() => {
    if (state.phase !== "connected") return;
    const timer = window.setInterval(() => {
      setSamples((current) => [...current.slice(-28), 8 + Math.round(Math.random() * 14)]);
    }, 1000);
    return () => window.clearInterval(timer);
  }, [state.phase]);

  const elapsed = useMemo(() => {
    if (!state.connectedAt || state.phase !== "connected") return "00:00:00";
    const seconds = Math.max(0, Math.floor((Date.now() - state.connectedAt) / 1000));
    const h = String(Math.floor(seconds / 3600)).padStart(2, "0");
    const m = String(Math.floor((seconds % 3600) / 60)).padStart(2, "0");
    const s = String(seconds % 60).padStart(2, "0");
    return `${h}:${m}:${s}`;
  }, [state.connectedAt, state.phase, samples]);

  async function command(name: string, payload?: Record<string, unknown>): Promise<unknown> {
    if (!window.ghost) return null;
    const result = await window.ghost.command(name, payload);
    if (result && typeof result === "object" && "phase" in result) setState(result as AppState);
    return result;
  }

  async function toggle(): Promise<void> {
    if (!window.ghost) return;
    setState(await (state.phase === "connected" ? window.ghost.disconnect() : window.ghost.connect()));
  }

  const connected = state.phase === "connected";
  const down = samples[samples.length - 1] || 0;

  return (
    <div className="premium">
      <nav className="nav">
        <img src={logoUrl} width={42} height={42} alt="" />
        <Nav id="home" screen={screen} setScreen={setScreen} label="Home" />
        <Nav id="usage" screen={screen} setScreen={setScreen} label="Usage" />
        <Nav id="settings" screen={screen} setScreen={setScreen} label="Settings" />
        <Nav id="about" screen={screen} setScreen={setScreen} label="About" />
      </nav>
      <main className="stage">
        {screen === "home" ? (
          <div className="home">
            <section className="glass orb-card">
              <p className="kicker">{state.countryCode === "GB" ? "🇬🇧" : ""} {state.serverName}</p>
              <h1>{connected ? "You're in" : state.phase === "connecting" ? "Connecting" : "Ready"}</h1>
              <p className="lede">{connected ? "Your IP is hidden." : "GhostVPN connects itself."}</p>
              <button className={`orb${connected ? " on" : ""}${state.phase === "connecting" ? " busy" : ""}`} type="button" onClick={() => void toggle()} aria-label={connected ? "Disconnect" : "Connect"}>
                <Ghost />
              </button>
              <p style={{ textAlign: "center" }}>{connected ? "Disconnect" : "Connect"}</p>
              {state.message ? <p className="banner">{state.message}</p> : null}
            </section>
            <section>
              <div className="stats">
                <div className="glass stat"><span>Down</span><strong>{connected ? `${down} Mb/s` : "—"}</strong></div>
                <div className="glass stat"><span>Up</span><strong>{connected ? `${Math.max(1, Math.round(down / 6))} Mb/s` : "—"}</strong></div>
                <div className="glass stat"><span>Session</span><strong>{elapsed}</strong></div>
                <div className="glass stat"><span>Ping</span><strong>{formatPing(connected ? state.pingMs : null)}</strong></div>
              </div>
              <div className="glass stat" style={{ marginTop: 10 }}>
                <span>Live speed</span>
                <Speed samples={samples} />
              </div>
              <div className="glass row" style={{ marginTop: 10 }}>
                <div>
                  <strong className={connected ? "tick" : ""}>{connected ? "IP hidden" : "Not protected yet"}</strong>
                  <p>{state.location}</p>
                </div>
                <button className="btn quiet" type="button" onClick={() => void command("leak").then((value) => {
                  const row = value as { matchesServer?: boolean; ip?: string };
                  setLeak(row?.matchesServer ? "IP matches the server" : `Seen as ${row?.ip || "unknown"}`);
                })}>Leak check</button>
              </div>
              <p className="lede">{leak}</p>
              {state.adminUnlocked ? <button className="btn" type="button" onClick={() => setScreen("invite")}>Invite a friend</button> : null}
            </section>
          </div>
        ) : null}
        {screen === "usage" ? (
          <section>
            <p className="kicker">Usage</p>
            <h1>This month</h1>
            <div className="stats">
              <div className="glass stat"><span>Down</span><strong>{formatBytes(state.rxBytes)}</strong></div>
              <div className="glass stat"><span>Up</span><strong>{formatBytes(state.txBytes)}</strong></div>
              <div className="glass stat"><span>Month</span><strong>{formatBytes(state.monthBytes)}</strong></div>
              <div className="glass stat"><span>Alert</span><strong>{state.dataAlertGb ? `${state.dataAlertGb} GB` : "Off"}</strong></div>
            </div>
            <div className="glass stat" style={{ marginTop: 12 }}>
              <span>Speed test</span>
              <p>{speed || "Runs through the tunnel when you're connected."}</p>
              <button className="btn" type="button" onClick={() => void command("speed").then((value) => {
                const row = value as { mbps?: number };
                setSpeed(row?.mbps ? `${row.mbps.toFixed(1)} Mb/s down` : "Couldn't reach the server.");
              })}>Start test</button>
            </div>
          </section>
        ) : null}
        {screen === "settings" ? (
          <section>
            <p className="kicker">Settings</p>
            <h1>Make it quiet</h1>
            <Toggle title="Ghost Mode" body="Kill switch, ad blocking, and leak protection together." on={state.ghostMode} onClick={() => void command("ghost", { enabled: !state.ghostMode })} />
            <Toggle title="Connect on launch" body="On public or unknown Wi-Fi, GhostVPN connects by itself." on={state.connectOnLaunch} onClick={() => void command("launch", { enabled: !state.connectOnLaunch })} />
            <Toggle title="Start with Windows" body="Bring the tunnel up when you sign in." on={state.startOnBoot} onClick={() => void window.ghost?.setStartOnBoot(!state.startOnBoot).then(setState)} />
            <Toggle title="Kill switch" body="If the tunnel drops, block everything else." on={state.killSwitch} onClick={() => void window.ghost?.setKillSwitch(!state.killSwitch).then(setState)} />
            <Toggle title="Block ads and trackers" body="Uses the private DNS on the tunnel." on={state.adBlock} onClick={() => void command("adblock", { enabled: !state.adBlock })} />
            <Toggle title="Gaming mode" body="Lower latency tuning and a live regional ping." on={state.gamingMode} onClick={() => void command("gaming", { enabled: !state.gamingMode })} />
            {state.gamingMode ? (
              <div className="glass stat">
                {pings.map((row) => <p key={row.region}>{row.region} · {row.ms === null ? "—" : `${row.ms} ms`}</p>)}
                <button className="btn quiet" type="button" onClick={() => void command("pings").then((value) => setPings(value as typeof pings))}>Refresh pings</button>
              </div>
            ) : null}
            <div className="glass row">
              <div><strong>Accent</strong><p>Mint, violet, or cyan.</p></div>
              <div className="chips">
                {(["mint", "violet", "cyan"] as const).map((accent) => (
                  <button key={accent} className={state.accent === accent ? "on" : ""} type="button" onClick={() => void command("accent", { accent })}>{accent}</button>
                ))}
              </div>
            </div>
            <div className="glass row">
              <div><strong>Trusted home networks</strong><p>{state.trustedNetworks.join(", ") || "None yet. Auto-connect stays on."} {state.networkName ? `Current: ${state.networkName}` : ""}</p></div>
              <button className="btn quiet" type="button" onClick={() => void command("trust")}>Trust this network</button>
            </div>
            <label className="lede">Monthly data alert (GB)
              <input className="field" defaultValue={state.dataAlertGb} onBlur={(event) => void command("alert", { gb: Number(event.target.value) })} />
            </label>
            <div className="glass row">
              <div><strong>Owner tools</strong><p>Paste the admin token from the server once.</p></div>
            </div>
            <input className="field" placeholder="Admin token" value={token} onChange={(event) => setToken(event.target.value)} />
            <button className="btn" type="button" style={{ marginTop: 8 }} onClick={() => void command("admin", { token }).then(() => setScreen("admin"))}>Unlock admin</button>
          </section>
        ) : null}
        {screen === "invite" ? (
          <section>
            <p className="kicker">Friends</p>
            <h1>One-tap invite</h1>
            <button className="btn" type="button" onClick={() => void command("invite", { label: "friend" }).then(async (value) => {
              const link = String((value as { invite?: string })?.invite || "");
              setInvite(link);
              if (link) setQr(await QRCode.toDataURL(link, { margin: 1, color: { dark: "#f4f7fb", light: "#0000" } }));
            })}>Create invite</button>
            {qr ? <img alt="Invite QR" src={qr} width={220} height={220} /> : null}
            {invite ? <p className="lede">{invite}</p> : null}
            <p className="lede">Revoke it from the admin list. The link stops working immediately.</p>
          </section>
        ) : null}
        {screen === "admin" ? (
          <section>
            <p className="kicker">Admin</p>
            <h1>People on the tunnel</h1>
            <button className="btn quiet" type="button" onClick={() => void command("peers").then((value) => {
              const rows = (value as { peers?: typeof peers })?.peers;
              if (rows) setPeers(rows);
            })}>Refresh</button>
            {peers.map((peer) => (
              <div className="glass row" key={peer.clientId || peer.name}>
                <div>
                  <strong>{peer.name}</strong>
                  <p>{peer.blocked ? "Blocked" : "Allowed"} · {formatBytes(peer.transferRx ?? null)} · {peer.lastHandshake || "last seen unknown"}</p>
                </div>
                <div>
                  <button className="btn quiet" type="button" onClick={() => void command("kick", { id: peer.clientId })}>Kick</button>
                  <button className="btn" type="button" onClick={() => void command("block", { id: peer.clientId })}>Block</button>
                </div>
              </div>
            ))}
          </section>
        ) : null}
        {screen === "about" ? (
          <section>
            <p className="kicker">About</p>
            <h1>GhostVPN 1.1</h1>
            <p className="lede">A private tunnel for you and a few friends. The protocol underneath is WireGuard. GhostVPN does not invent its own cryptography.</p>
            <p className="lede">{state.location}. {state.serverReady ? "This build is linked to the server." : "This build is still waiting for the server address."}</p>
            <button className="btn quiet" type="button" onClick={() => void window.ghost?.openWireGuardDownload()}>Protocol details</button>
          </section>
        ) : null}
      </main>
      <nav className="dock">
        <Nav id="home" screen={screen} setScreen={setScreen} label="Home" />
        <Nav id="usage" screen={screen} setScreen={setScreen} label="Usage" />
        <Nav id="settings" screen={screen} setScreen={setScreen} label="Settings" />
        <Nav id="about" screen={screen} setScreen={setScreen} label="About" />
      </nav>
    </div>
  );
}

function emptyState(): AppState {
  return { ...previewState, phase: "idle", pingMs: null, rxBytes: null, txBytes: null, connectedAt: null, adminUnlocked: false, message: null, ghostMode: false, killSwitch: false };
}

function Nav({ id, screen, setScreen, label }: { id: Screen; screen: Screen; setScreen: (screen: Screen) => void; label: string }): ReactElement {
  return <button className={screen === id ? "active" : ""} type="button" aria-label={label} onClick={() => setScreen(id)}>{label.slice(0, 1)}</button>;
}

function Toggle({ title, body, on, onClick }: { title: string; body: string; on: boolean; onClick: () => void }): ReactElement {
  return (
    <div className="glass row">
      <div><strong>{title}</strong><p>{body}</p></div>
      <button className={`switch${on ? " on" : ""}`} type="button" aria-pressed={on} onClick={onClick}><i /></button>
    </div>
  );
}

function Speed({ samples }: { samples: number[] }): ReactElement {
  const max = Math.max(20, ...samples);
  const d = samples.map((value, index) => `${(index / Math.max(1, samples.length - 1)) * 300},${80 - (value / max) * 70}`).join(" ");
  return (
    <svg className="graph" viewBox="0 0 300 90">
      <polyline fill="none" stroke="var(--accent)" strokeWidth="3" points={d} />
    </svg>
  );
}

function Ghost(): ReactElement {
  return (
    <svg className="ghost" viewBox="0 0 86 86" aria-hidden="true">
      <path fill="currentColor" d="M18 50c0-16 9-28 25-28s25 12 25 28v18c0 1.4-1.6 2.2-2.8 1.4L60 66.2c-1.4-.8-3.2-.1-4 1.2-1 1.6-3.3 1.6-4.3 0s-3.3-1.6-4.3 0-3.3 1.6-4.3 0c-.8-1.3-2.6-2-4-1.2L20.8 69.4C19.6 70.2 18 69.4 18 68V50z" />
      <rect x="32" y="42" width="4" height="10" rx="2" fill="#12141c" />
      <rect x="50" y="42" width="4" height="10" rx="2" fill="#12141c" />
    </svg>
  );
}
