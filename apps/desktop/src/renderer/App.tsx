import { useEffect, useState, type ReactElement, type ReactNode } from "react";
import logoUrl from "../../../../design/logo.svg";
import jsQR from "jsqr";
import type { AppState } from "../shared/types";
import { formatBytes, formatPing } from "../shared/wg";
import { Button } from "./components/ui/button";
import { ErrorDialog } from "./components/ui/dialog";
import { Input } from "./components/ui/input";
import { Switch } from "./components/ui/switch";

type Screen = "home" | "add" | "settings";
type AddMode = "invite" | "qr" | "file";

const empty: AppState = {
  phase: "idle",
  profile: null,
  pingMs: null,
  rxBytes: null,
  txBytes: null,
  killSwitch: false,
  startOnBoot: false,
  message: null,
  wireguardInstalled: true,
  mock: false,
};

export function App(): ReactElement {
  const [state, setState] = useState<AppState>(empty);
  const [screen, setScreen] = useState<Screen>("home");
  const [ready, setReady] = useState(false);
  const [invite, setInvite] = useState("");
  const [mode, setMode] = useState<AddMode>("invite");
  const [busy, setBusy] = useState(false);
  const [dialog, setDialog] = useState<string | null>(null);

  useEffect(() => {
    const ghost = window.ghost;
    if (!ghost) {
      setReady(true);
      return;
    }
    void ghost.getState().then((next) => {
      setState(next);
      setReady(true);
    });
    const offState = ghost.onState(setState);
    const offInvite = ghost.onInvite((text) => {
      setInvite(text);
      setScreen("add");
      setMode("invite");
    });
    return () => {
      offState();
      offInvite();
    };
  }, []);

  useEffect(() => {
    if (state.message) setDialog(state.message);
  }, [state.message]);

  async function toggleTunnel(): Promise<void> {
    if (!state.profile) {
      setScreen("add");
      return;
    }
    const next = state.phase === "connected" ? await window.ghost.disconnect() : await window.ghost.connect();
    setState(next);
  }

  async function submitInvite(text: string): Promise<void> {
    setBusy(true);
    try {
      const result = await window.ghost.importText(text);
      setState(result.state);
      if (result.ok) {
        setInvite("");
        setScreen("home");
      }
    } finally {
      setBusy(false);
    }
  }

  async function onQr(file: File): Promise<void> {
    const bitmap = await createImageBitmap(file);
    const canvas = document.createElement("canvas");
    canvas.width = bitmap.width;
    canvas.height = bitmap.height;
    const context = canvas.getContext("2d");
    if (!context) return;
    context.drawImage(bitmap, 0, 0);
    const image = context.getImageData(0, 0, canvas.width, canvas.height);
    const code = jsQR(image.data, image.width, image.height);
    if (!code?.data) {
      setDialog("That image doesn't have a QR code GhostVPN can read.");
      return;
    }
    await submitInvite(code.data);
  }

  const connected = state.phase === "connected";
  const connecting = state.phase === "connecting";
  const total = state.rxBytes === null && state.txBytes === null ? null : (state.rxBytes ?? 0) + (state.txBytes ?? 0);

  return (
    <div className="app">
      <aside className="rail">
        <img className="mark" src={logoUrl} alt="" />
        <RailButton label="Tunnel" active={screen === "home"} onClick={() => setScreen("home")}>
          <ShieldIcon />
        </RailButton>
        <RailButton label="Add a tunnel" active={screen === "add"} onClick={() => setScreen("add")}>
          <PlusIcon />
        </RailButton>
        <RailButton label="Settings" active={screen === "settings"} onClick={() => setScreen("settings")}>
          <GearIcon />
        </RailButton>
      </aside>
      <main className="stage">
        {!ready ? <p className="lede">Waking up…</p> : null}
        {ready && screen === "home" ? (
          <div className="stack">
            <p className="kicker">{state.profile?.name ?? "GhostVPN"}</p>
            <h1 className="title">
              {connected ? "You're in" : state.profile ? "Ready when you are" : "No tunnel yet"}
            </h1>
            <p className="lede">
              {connected
                ? "Ads and trackers stay on the doorstep."
                : state.profile
                  ? "A quiet tunnel for you and a few friends."
                  : "Add one with the invite you were sent."}
            </p>
            <div className="orb-wrap">
              <button
                className={`orb${connected ? " is-connected" : ""}${connecting ? " is-connecting" : ""}`}
                type="button"
                onClick={() => void toggleTunnel()}
                disabled={connecting}
                aria-label={connected ? "Disconnect" : state.profile ? "Connect" : "Add a tunnel"}
              >
                <GhostMark />
              </button>
              <div className="orb-caption">{connecting ? "Connecting" : connected ? "Disconnect" : state.profile ? "Connect" : "Add a tunnel"}</div>
            </div>
            <div className="chips">
              <span className={`chip${connected ? " live" : ""}`}>
                <i className="dot" />
                <strong>{connected ? "Connected" : connecting ? "Connecting" : "Offline"}</strong>
              </span>
              <span className="chip">
                <strong>{formatPing(connected ? state.pingMs : null)}</strong>
              </span>
              <span className="chip">
                <strong>{connected ? formatBytes(total) : "No traffic yet"}</strong>
              </span>
            </div>
            {connected ? (
              <p className="note" style={{ marginTop: 16 }}>
                Down {formatBytes(state.rxBytes)} · Up {formatBytes(state.txBytes)}
                {state.profile ? ` · ${state.profile.endpoint}` : ""}
              </p>
            ) : null}
            {!state.wireguardInstalled && !state.mock ? (
              <Button variant="primary" style={{ marginTop: 18 }} onClick={() => void window.ghost.openWireGuardDownload()}>
                Install WireGuard for Windows
              </Button>
            ) : null}
          </div>
        ) : null}
        {ready && screen === "add" ? (
          <div className="panel">
            <h2>Add a tunnel</h2>
            <p className="lede">Paste the invite you were sent, or bring a config you already have.</p>
            <div className="seg" role="tablist">
              <button className={mode === "invite" ? "active" : ""} type="button" onClick={() => setMode("invite")}>
                Invite
              </button>
              <button className={mode === "qr" ? "active" : ""} type="button" onClick={() => setMode("qr")}>
                QR image
              </button>
              <button className={mode === "file" ? "active" : ""} type="button" onClick={() => setMode("file")}>
                .conf file
              </button>
            </div>
            {mode === "invite" ? (
              <>
                <Input
                  aria-label="Invite"
                  placeholder="ghostvpn://import?host=…"
                  value={invite}
                  onChange={(event) => setInvite(event.target.value)}
                />
                <Button variant="primary" block disabled={busy || !invite.trim()} onClick={() => void submitInvite(invite)}>
                  {busy ? "Fetching your tunnel…" : "Add this tunnel"}
                </Button>
              </>
            ) : null}
            {mode === "qr" ? (
              <label className="btn block" style={{ textAlign: "center" }}>
                Choose a QR image
                <input
                  className="sr"
                  type="file"
                  accept="image/*"
                  onChange={(event) => {
                    const file = event.target.files?.[0];
                    if (file) void onQr(file);
                  }}
                />
              </label>
            ) : null}
            {mode === "file" ? (
              <label className="btn block" style={{ textAlign: "center" }}>
                Choose a .conf file
                <input
                  className="sr"
                  type="file"
                  accept=".conf,text/plain"
                  onChange={(event) => {
                    const file = event.target.files?.[0];
                    if (!file) return;
                    void file.text().then((text) => submitInvite(text));
                  }}
                />
              </label>
            ) : null}
            <p className="note">The invite carries a certificate pin, so the app can tell it's your server and not a lookalike.</p>
          </div>
        ) : null}
        {ready && screen === "settings" ? (
          <div className="panel">
            <h2>Settings</h2>
            <p className="lede">Small switches. The tunnel itself is still WireGuard.</p>
            <div className="setting">
              <div>
                <h3>Start when I sign in</h3>
                <p>The tunnel comes up with Windows, and the app opens so you can see it.</p>
              </div>
              <Switch
                checked={state.startOnBoot}
                aria-label="Start when I sign in"
                onCheckedChange={(checked) => void window.ghost.setStartOnBoot(checked).then(setState)}
              />
            </div>
            <div className="setting">
              <div>
                <h3>Kill switch</h3>
                <p>If the tunnel drops, block everything that isn't inside it. Windows will ask for permission.</p>
              </div>
              <Switch
                checked={state.killSwitch}
                aria-label="Kill switch"
                onCheckedChange={(checked) => void window.ghost.setKillSwitch(checked).then(setState)}
              />
            </div>
            <div className="server-card">
              <div>
                <h3>Official WireGuard</h3>
                <p>
                  GhostVPN drives the Windows tunnel service. It doesn't invent its own cryptography.
                  {state.mock ? " This copy is running in preview mode." : ""}
                </p>
              </div>
            </div>
          </div>
        ) : null}
      </main>
      <ErrorDialog
        message={dialog}
        onClose={() => {
          setDialog(null);
          if (state.phase === "error") setState({ ...state, phase: state.profile ? "idle" : "idle", message: null });
        }}
      />
    </div>
  );
}

function RailButton({
  label,
  active,
  onClick,
  children,
}: {
  label: string;
  active: boolean;
  onClick: () => void;
  children: ReactNode;
}): ReactElement {
  return (
    <button className={`rail-btn${active ? " active" : ""}`} type="button" aria-label={label} onClick={onClick}>
      {children}
    </button>
  );
}

function GhostMark(): ReactElement {
  return (
    <svg className="ghost" viewBox="0 0 86 86" aria-hidden="true">
      <path className="ghost-body" d="M18 48c0-14 8-26 25-26s25 12 25 26v20c0 2-2 3.2-3.6 2-2-1.6-4.2-2.2-6.4-1-2.2 1.3-4.2 1.8-6.4.3-2.2-1.4-4.4-2-6.6-.4-2.2 1.5-4.4 1.7-6.6.2-2.1-1.4-4.2-1.5-6.2-.1-1.6 1.1-3.8.6-3.8-1.7V48z" />
      <ellipse className="ghost-eye" cx="34" cy="46" rx="3.1" ry="4.6" />
      <ellipse className="ghost-eye" cx="52" cy="46" rx="3.1" ry="4.6" />
      <path className="ghost-smile" d="M37 56c1.6 1.6 3.3 2.3 6 2.3s4.4-.7 6-2.3" />
      <circle className="spark" cx="62" cy="28" r="3" />
    </svg>
  );
}

function ShieldIcon(): ReactElement {
  return (
    <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7">
      <path d="M12 3l7 3v6c0 4.2-2.8 7.2-7 8.5C7.8 19.2 5 16.2 5 12V6l7-3z" />
    </svg>
  );
}

function PlusIcon(): ReactElement {
  return (
    <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7">
      <path d="M12 5v14M5 12h14" />
    </svg>
  );
}

function GearIcon(): ReactElement {
  return (
    <svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.7">
      <circle cx="12" cy="12" r="3" />
      <path d="M12 3v2M12 19v2M3 12h2M19 12h2M5.6 5.6l1.4 1.4M17 17l1.4 1.4M18.4 5.6 17 7M7 17l-1.4 1.4" />
    </svg>
  );
}
