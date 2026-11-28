import { useEffect, useRef, useState, type ReactElement } from "react";

type Props = { on: boolean; busy: boolean; onClick: () => void; connectedUrl: string; disconnectedUrl: string };

/**
 * The reaper orb. Turning on: ember ignite, a ring sweeps round once and the art
 * crossfades to the lit reaper while embers drift. Turning off: a collapse ring
 * and a slow power-down to standby. While busy a comet ring and shimmer loop.
 * Everything is CSS transforms and opacity so it runs on the compositor at 60fps,
 * and prefers-reduced-motion swaps it all for a plain fade.
 */
export function Orb({ on, busy, onClick, connectedUrl, disconnectedUrl }: Props): ReactElement {
  const previous = useRef(on);
  const [burst, setBurst] = useState<"ignite" | "powerdown" | "">("");
  const [burstKey, setBurstKey] = useState(0);

  useEffect(() => {
    if (previous.current !== on) {
      setBurst(on ? "ignite" : "powerdown");
      setBurstKey((key) => key + 1);
      previous.current = on;
    }
  }, [on]);

  const classes = ["orb", on ? "is-on" : "is-off", busy ? "is-busy" : "", burst ? `burst-${burst}` : ""].filter(Boolean).join(" ");
  return (
    <button className={classes} type="button" onClick={onClick} aria-label={on ? "Disconnect" : "Connect"}>
      <span className="orb-glow" />
      <span className="orb-breath" />
      {burst ? <span key={`ring-${burstKey}`} className={`orb-burst ${burst}`} /> : null}
      {burst === "ignite" ? (
        <svg key={`sweep-${burstKey}`} className="orb-sweep" viewBox="0 0 200 200">
          <defs>
            <linearGradient id="sweepGrad" x1="0" y1="0" x2="1" y2="1">
              <stop offset="0" style={{ stopColor: "var(--mint)" }} />
              <stop offset="1" style={{ stopColor: "var(--violet)" }} />
            </linearGradient>
          </defs>
          <circle cx="100" cy="100" r="96" />
        </svg>
      ) : null}
      {busy ? (
        <svg className="orb-spin" viewBox="0 0 200 200">
          <circle cx="100" cy="100" r="96" />
        </svg>
      ) : null}
      <span className="orb-sphere">
        <img className="art art-off" src={disconnectedUrl} alt="" />
        <img className="art art-on" src={connectedUrl} alt="" />
        <span className="shimmer" />
        <span className="specular" />
      </span>
      <span className="embers" aria-hidden>
        {Array.from({ length: 12 }, (_, index) => (
          <i key={index} style={{ ["--a" as string]: `${index * 30}deg`, ["--d" as string]: `${(index % 4) * 0.45}s` }} />
        ))}
      </span>
    </button>
  );
}
