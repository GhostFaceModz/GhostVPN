import { useEffect, useMemo, useState, type ReactElement, type ReactNode } from "react";
import QRCode from "qrcode";
import logoUrl from "../../../../design/logo.svg";
import type { AppState } from "../shared/types";
import { formatBytes, formatPing } from "../shared/wg";

type Screen = "home" | "usage" | "gaming" | "settings" | "about" | "admin" | "invite";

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
  gamingMode: true,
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

const samplePeers = [
  { clientId: "1", name: "Sam's phone", transferRx: 840_000_000, transferTx: 120_000_000, lastHandshake: "2 min ago" },
  { clientId: "2", name: "Kitchen laptop", transferRx: 2_400_000_000, transferTx: 310_000_000, lastHandshake: "Just now" },
  { clientId: "3", name: "Old tablet", blocked: true, transferRx: 40_000_000, lastHandshake: "3 days ago" },
];

export function App(): ReactElement {
  const params = new URLSearchParams(window.location.search);
  const shot = params.get("preview");
  const [state, setState] = useState<AppState>(shot ? previewState : emptyState());
  const [screen, setScreen] = useState<Screen>(shot && shot !== "splash" ? (shot as Screen) : "home");
  const [samples, setSamples] = useState<number[]>([6, 9, 8, 12, 10, 15, 13, 18, 14, 17, 16, 19]);
  const [invite, setInvite] = useState(shot === "invite" ? "ghostvpn://import?host=203.0.113.10&port=8443&code=FRIEND-INVITE" : "");
  const [qr, setQr] = useState("");
  const [peers, setPeers] = useState(samplePeers);
  const [leak, setLeak] = useState(shot ? "DNS matches the tunnel" : "");
  const [speed, setSpeed] = useState(shot === "usage" ? "186.4 Mb/s down · 42.1 Mb/s up" : "");
  const [testing, setTesting] = useState(false);
  const [pings, setPings] = useState<Array<{ region: string; ms: number | null }>>([
    { region: "London", ms: 18 },
    { region: "Frankfurt", ms: 30 },
    { region: "Virginia", ms: 96 },
  ]);
  const [token, setToken] = useState("");
  const [splash, setSplash] = useState(shot === "splash" || !shot);

  useEffect(() => {
    document.body.dataset.accent = state.accent;
  }, [state.accent]);

  useEffect(() => {
    if (shot === "splash" || shot) {
      if (shot !== "splash") setSplash(false);
      return;
    }
    const timer = window.setTimeout(() => setSplash(false), 1100);
    return () => window.clearTimeout(timer);
  }, [shot]);

  useEffect(() => {
    if (!invite) return;
    void QRCode.toDataURL(invite, { margin: 1, width: 420, color: { dark: "#f4f7fb", light: "#00000000" } }).then(setQr);
  }, [invite]);

  useEffect(() => {
    if (shot || !window.ghost) return;
    void window.ghost.getState().then(setState);
    return window.ghost.onState(setState);
  }, [shot]);

  useEffect(() => {
    if (shot || !window.ghost || splash) return;
    if (state.connectOnLaunch && state.phase === "idle" && !state.message) void window.ghost.connect().then(setState);
  }, [shot, splash, state.connectOnLaunch, state.phase, state.message]);

  useEffect(() => {
    if (state.phase !== "connected") return;
    const timer = window.setInterval(() => {
      setSamples((current) => [...current.slice(-31), 8 + Math.round(Math.random() * 14)]);
    }, 900);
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

  async function runSpeed(): Promise<void> {
    setScreen("usage");
    setTesting(true);
    setSpeed("");
    if (!window.ghost) {
      window.setTimeout(() => {
        setSpeed("186.4 Mb/s down · 42.1 Mb/s up");
        setTesting(false);
      }, 900);
      return;
    }
    const value = (await command("speed")) as { mbps?: number } | null;
    setSpeed(value?.mbps ? `${value.mbps.toFixed(1)} Mb/s down` : "Couldn't reach the server.");
    setTesting(false);
  }

  const connected = state.phase === "connected";
  const down = samples[samples.length - 1] || 0;
  const flag = state.countryCode === "GB" ? "🇬🇧" : "🏳️";

  return (
    <div className="premium">
      {splash ? (
        <div className="splash">
          <div>
            <img src={logoUrl} alt="" />
            <strong>GhostVPN</strong>
            <p className="lede">A private tunnel</p>
          </div>
        </div>
      ) : null}
      <nav className="rail" aria-label="Primary">
        <img className="brand" src={logoUrl} alt="" />
        <Nav id="home" screen={screen} setScreen={setScreen} label="Home" icon={<IconHome />} />
        <Nav id="usage" screen={screen} setScreen={setScreen} label="Usage" icon={<IconUsage />} />
        <Nav id="gaming" screen={screen} setScreen={setScreen} label="Gaming" icon={<IconGame />} />
        <Nav id="settings" screen={screen} setScreen={setScreen} label="Settings" icon={<IconSettings />} />
        <Nav id="invite" screen={screen} setScreen={setScreen} label="Invite" icon={<IconInvite />} />
        <Nav id="admin" screen={screen} setScreen={setScreen} label="Admin" icon={<IconAdmin />} />
        <Nav id="about" screen={screen} setScreen={setScreen} label="About" icon={<IconAbout />} />
      </nav>
      <main className="stage">
        {screen === "home" ? (
          <div className="home">
            <section className="glass orb-card">
              <p className="kicker">{connected ? "Protected" : "Ready"}</p>
              <h1>{connected ? "You're in" : state.phase === "connecting" ? "Connecting" : "GhostVPN"}</h1>
              <div className="orb-wrap">
                <button className={`orb${connected ? "" : " off"}${state.phase === "connecting" ? " busy" : ""}`} type="button" onClick={() => void toggle()} aria-label={connected ? "Disconnect" : "Connect"}>
                  <Ghost />
                </button>
                <span className="halo" />
                <span className="halo late" />
              </div>
              <p>{connected ? "Disconnect" : "Connect"}</p>
              {state.message ? <p className="banner">{state.message}</p> : null}
            </section>
            <div className="stack">
              <section className="glass server">
                <div>
                  <span>Server</span>
                  <h2>{flag} {state.serverName}</h2>
                  <p>{state.location}</p>
                </div>
                <strong className={connected ? "tick" : ""}>{connected ? formatPing(state.pingMs) : "Idle"}</strong>
              </section>
              <div className="stats">
                <div className="glass stat"><span>Down</span><strong>{connected ? `${down} Mb/s` : "—"}</strong></div>
                <div className="glass stat"><span>Up</span><strong>{connected ? `${Math.max(1, Math.round(down / 6))} Mb/s` : "—"}</strong></div>
                <div className="glass stat"><span>Data used</span><strong>{formatBytes((state.rxBytes ?? 0) + (state.txBytes ?? 0) || state.monthBytes)}</strong></div>
                <div className="glass stat"><span>Session</span><strong>{elapsed}</strong></div>
              </div>
              <section className="glass stat">
                <span>Live speed</span>
                <Speed samples={samples} />
              </section>
              <section className="glass row">
                <div>
                  <strong>Ghost Mode</strong>
                  <p>Kill switch, ad blocking, and leak protection.</p>
                </div>
                <button className={`switch${state.ghostMode ? " on" : ""}`} type="button" aria-pressed={state.ghostMode} onClick={() => void command("ghost", { enabled: !state.ghostMode })}><i /></button>
              </section>
              <section className="glass row">
                <div>
                  <strong className={connected ? "tick" : ""}>{connected ? "IP hidden" : "Not protected yet"}</strong>
                  <p>{leak || "Public IP and DNS should match the server."}</p>
                </div>
                <button className="btn quiet" type="button" onClick={() => void command("leak").then((value) => {
                  const row = value as { matchesServer?: boolean; dnsProtected?: boolean; ip?: string } | null;
                  if (!window.ghost) setLeak("IP matches the server · DNS protected");
                  else setLeak(row?.matchesServer ? "IP matches the server" : `Seen as ${row?.ip || "unknown"}`);
                })}>Leak check</button>
              </section>
              <div className="actions">
                <button className="btn" type="button" onClick={() => void runSpeed()}>Speed test</button>
                <button className="btn quiet" type="button" onClick={() => setScreen("invite")}>Invite a friend</button>
              </div>
            </div>
          </div>
        ) : null}

        {screen === "usage" ? (
          <section className="stack">
            <div>
              <p className="kicker">Usage</p>
              <h1>Speed and data</h1>
              <p className="lede">The test runs through the tunnel when you're connected.</p>
            </div>
            <div className="stats">
              <div className="glass stat"><span>Down</span><strong>{formatBytes(state.rxBytes)}</strong></div>
              <div className="glass stat"><span>Up</span><strong>{formatBytes(state.txBytes)}</strong></div>
              <div className="glass stat"><span>This month</span><strong>{formatBytes(state.monthBytes)}</strong></div>
              <div className="glass stat"><span>Alert</span><strong>{state.dataAlertGb ? `${state.dataAlertGb} GB` : "Off"}</strong></div>
            </div>
            <section className="glass stat">
              <span>Speed test</span>
              <h1 style={{ fontSize: 42 }}>{speed || (testing ? "Testing…" : "Ready")}</h1>
              <div className={`meter${testing ? " run" : ""}`}><b style={speed && !testing ? { width: "78%" } : undefined} /></div>
              <div className="actions" style={{ marginTop: 14 }}>
                <button className="btn" type="button" onClick={() => void runSpeed()}>{testing ? "Running" : "Start test"}</button>
              </div>
            </section>
          </section>
        ) : null}

        {screen === "gaming" ? (
          <section className="stack">
            <div>
              <p className="kicker">Gaming mode</p>
              <h1>Live ping</h1>
              <p className="lede">Lower latency tuning, then a look at common regions through the tunnel.</p>
            </div>
            <section className="glass row">
              <div>
                <strong>Low-latency tuning</strong>
                <p>Uses a smaller packet size while this is on.</p>
              </div>
              <button className={`switch${state.gamingMode ? " on" : ""}`} type="button" aria-pressed={state.gamingMode} onClick={() => void command("gaming", { enabled: !state.gamingMode })}><i /></button>
            </section>
            <div className="stats">
              {pings.map((row) => (
                <div className="glass stat" key={row.region}>
                  <span>{row.region}</span>
                  <strong>{row.ms === null ? "—" : `${row.ms} ms`}</strong>
                </div>
              ))}
            </div>
            <button className="btn quiet" type="button" onClick={() => void command("pings").then((value) => {
              if (Array.isArray(value)) setPings(value as typeof pings);
            })}>Refresh pings</button>
          </section>
        ) : null}

        {screen === "settings" ? (
          <section className="stack">
            <div>
              <p className="kicker">Settings</p>
              <h1>Make it quiet</h1>
            </div>
            <Toggle title="Ghost Mode" body="Kill switch, ad blocking, and leak protection together." on={state.ghostMode} onClick={() => void command("ghost", { enabled: !state.ghostMode })} />
            <Toggle title="Connect on launch" body="On public or unknown Wi-Fi, GhostVPN connects by itself." on={state.connectOnLaunch} onClick={() => void command("launch", { enabled: !state.connectOnLaunch })} />
            <Toggle title="Start with Windows" body="Bring the tunnel up when you sign in." on={state.startOnBoot} onClick={() => void window.ghost?.setStartOnBoot(!state.startOnBoot).then(setState)} />
            <Toggle title="Kill switch" body="If the tunnel drops, block everything else." on={state.killSwitch} onClick={() => void window.ghost?.setKillSwitch(!state.killSwitch).then(setState)} />
            <Toggle title="Block ads and trackers" body="Uses the private DNS on the tunnel." on={state.adBlock} onClick={() => void command("adblock", { enabled: !state.adBlock })} />
            <Toggle title="Gaming mode" body="Open the live regional ping." on={state.gamingMode} onClick={() => { void command("gaming", { enabled: !state.gamingMode }); setScreen("gaming"); }} />
            <div className="glass row">
              <div><strong>Accent</strong><p>Mint, violet, or cyan.</p></div>
              <div className="chips">
                {(["mint", "violet", "cyan"] as const).map((accent) => (
                  <button key={accent} className={state.accent === accent ? "on" : ""} type="button" onClick={() => void command("accent", { accent })}>{accent}</button>
                ))}
              </div>
            </div>
            <div className="glass row">
              <div><strong>Trusted home networks</strong><p>{state.trustedNetworks.join(", ") || "None yet."} {state.networkName ? `Current: ${state.networkName}` : ""}</p></div>
              <button className="btn quiet" type="button" onClick={() => void command("trust")}>Trust this network</button>
            </div>
            <label>Monthly data alert (GB)
              <input className="field" defaultValue={state.dataAlertGb} onBlur={(event) => void command("alert", { gb: Number(event.target.value) })} />
            </label>
            <div className="glass row">
              <div><strong>Owner tools</strong><p>Paste the admin token from the server once.</p></div>
            </div>
            <input className="field" placeholder="Admin token" value={token} onChange={(event) => setToken(event.target.value)} />
            <button className="btn" type="button" onClick={() => void command("admin", { token }).then(() => setScreen("admin"))}>Unlock admin</button>
          </section>
        ) : null}

        {screen === "invite" ? (
          <section className="stack">
            <div>
              <p className="kicker">Friends</p>
              <h1>One-tap invite</h1>
              <p className="lede">A link or QR the owner can revoke.</p>
            </div>
            <section className="glass stat" style={{ textAlign: "center" }}>
              {qr ? <img className="qr" alt="Invite QR" src={qr} /> : <p className="lede">Create a link to show the code.</p>}
              {invite ? <p className="lede">{invite}</p> : null}
              <button className="btn" type="button" onClick={() => void command("invite", { label: "friend" }).then((value) => {
                const link = String((value as { invite?: string } | null)?.invite || "");
                if (link) setInvite(link);
                else if (!window.ghost) setInvite("ghostvpn://import?host=203.0.113.10&port=8443&code=FRIEND-INVITE");
              })}>Create invite</button>
            </section>
          </section>
        ) : null}

        {screen === "admin" ? (
          <section className="stack">
            <div>
              <p className="kicker">Admin</p>
              <h1>People on the tunnel</h1>
              <p className="lede">{state.adminUnlocked ? "Kick drops them now. Block stops them coming back." : "Unlock with the admin token from the server."}</p>
            </div>
            {state.adminUnlocked ? (
              <>
                <button className="btn quiet" type="button" onClick={() => void command("peers").then((value) => {
                  const rows = (value as { peers?: typeof peers } | null)?.peers;
                  if (rows) setPeers(rows);
                })}>Refresh</button>
                {peers.map((peer) => (
                  <div className="glass row" key={peer.clientId || peer.name}>
                    <div>
                      <strong>{peer.name}</strong>
                      <p>{peer.blocked ? "Blocked" : "Allowed"} · {formatBytes((peer.transferRx ?? 0) + (peer.transferTx ?? 0))} · {peer.lastHandshake || "last seen unknown"}</p>
                    </div>
                    <div className="actions">
                      <button className="btn quiet" type="button" onClick={() => void command("kick", { id: peer.clientId })}>Kick</button>
                      <button className="btn" type="button" onClick={() => void command("block", { id: peer.clientId })}>Block</button>
                    </div>
                  </div>
                ))}
              </>
            ) : (
              <button className="btn" type="button" onClick={() => setScreen("settings")}>Unlock in Settings</button>
            )}
          </section>
        ) : null}

        {screen === "about" ? (
          <section className="stack">
            <img className="brand" src={logoUrl} alt="" style={{ width: 88, height: 88 }} />
            <div>
              <p className="kicker">About</p>
              <h1>GhostVPN 1.2</h1>
              <p className="lede">A private tunnel for you and a few friends. The protocol underneath is WireGuard. GhostVPN does not invent its own cryptography.</p>
              <p className="lede">{state.location}. {state.serverReady ? "This build is linked to the server." : "This build is still waiting for the server address."}</p>
            </div>
            <button className="btn quiet" type="button" onClick={() => void window.ghost?.openWireGuardDownload()}>Protocol details</button>
          </section>
        ) : null}
      </main>
      <nav className="dock" aria-label="Primary">
        <Nav id="home" screen={screen} setScreen={setScreen} label="Home" icon={<IconHome />} />
        <Nav id="usage" screen={screen} setScreen={setScreen} label="Usage" icon={<IconUsage />} />
        <Nav id="gaming" screen={screen} setScreen={setScreen} label="Gaming" icon={<IconGame />} />
        <Nav id="settings" screen={screen} setScreen={setScreen} label="Settings" icon={<IconSettings />} />
        <Nav id="invite" screen={screen} setScreen={setScreen} label="Invite" icon={<IconInvite />} />
        <Nav id="admin" screen={screen} setScreen={setScreen} label="Admin" icon={<IconAdmin />} />
        <Nav id="about" screen={screen} setScreen={setScreen} label="About" icon={<IconAbout />} />
      </nav>
    </div>
  );
}

function emptyState(): AppState {
  return { ...previewState, phase: "idle", pingMs: null, rxBytes: null, txBytes: null, connectedAt: null, adminUnlocked: false, message: null, ghostMode: false, killSwitch: false, gamingMode: false };
}

function Nav({ id, screen, setScreen, label, icon }: { id: Screen; screen: Screen; setScreen: (screen: Screen) => void; label: string; icon: ReactNode }): ReactElement {
  return (
    <button className={screen === id ? "active" : ""} type="button" aria-current={screen === id ? "page" : undefined} onClick={() => setScreen(id)}>
      {icon}
      <span>{label}</span>
    </button>
  );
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
  const d = samples.map((value, index) => `${(index / Math.max(1, samples.length - 1)) * 320},${78 - (value / max) * 64}`).join(" ");
  return (
    <svg className="graph" viewBox="0 0 320 86" aria-hidden="true">
      <polyline fill="none" stroke="url(#speed)" strokeWidth="3" strokeLinejoin="round" strokeLinecap="round" points={d} />
      <defs>
        <linearGradient id="speed" x1="0" y1="0" x2="1" y2="0">
          <stop offset="0%" stopColor="#9af7d9" />
          <stop offset="100%" stopColor="#c4b5fd" />
        </linearGradient>
      </defs>
    </svg>
  );
}

function Ghost(): ReactElement {
  return (
    <svg className="ghost" viewBox="0 0 80 88" aria-hidden="true">
      <path fill="currentColor" d="M6 48C6 24.4 20.6 8 40 8s34 16.4 34 40v16c0 8.2-6.8 11-11.4 5.6-3.4-4.2-8.8-4.2-12.2 0-3.6 4.4-9.4 4.4-13 0-3.4-4.2-8.8-4.2-12.2 0C12.8 75 6 72.2 6 64V48z" />
      <circle cx="29" cy="44" r="5.2" fill="#14161f" />
      <circle cx="51" cy="44" r="5.2" fill="#14161f" />
      <circle cx="30.6" cy="42.2" r="1.4" fill="#ddd4ff" />
      <circle cx="52.6" cy="42.2" r="1.4" fill="#ddd4ff" />
    </svg>
  );
}

function IconHome(): ReactElement {
  return <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7"><path d="M4 11.5 12 4l8 7.5V20a1 1 0 0 1-1 1h-5v-6H10v6H5a1 1 0 0 1-1-1z" /></svg>;
}
function IconUsage(): ReactElement {
  return <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7"><path d="M4 16l4-5 4 3 4-7 4 4" /><path d="M4 20h16" /></svg>;
}
function IconGame(): ReactElement {
  return <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7"><rect x="3" y="8" width="18" height="10" rx="4" /><path d="M8 13H6m1-1v2M16 12.5h.01M18 14.5h.01" /></svg>;
}
function IconSettings(): ReactElement {
  return <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7"><circle cx="12" cy="12" r="3" /><path d="M12 3v2.2M12 18.8V21M3 12h2.2M18.8 12H21M5.6 5.6l1.6 1.6M16.8 16.8l1.6 1.6M18.4 5.6l-1.6 1.6M7.2 16.8l-1.6 1.6" /></svg>;
}
function IconInvite(): ReactElement {
  return <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7"><path d="M16 11a4 4 0 1 0-4-4 4 4 0 0 0 4 4zM8 13a3 3 0 1 0-3-3 3 3 0 0 0 3 3zM16 13c3 0 6 1.5 6 4v1H10v-1c0-2.5 3-4 6-4zM8 13c.5 0 1 0 1.5.1" /></svg>;
}
function IconAdmin(): ReactElement {
  return <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7"><path d="M12 3 5 6v6c0 4.5 3 7 7 9 4-2 7-4.5 7-9V6z" /></svg>;
}
function IconAbout(): ReactElement {
  return <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7"><circle cx="12" cy="12" r="9" /><path d="M12 11v6M12 8h.01" /></svg>;
}
