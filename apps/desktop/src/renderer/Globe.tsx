import { useEffect, useRef, type ReactElement } from "react";
import dotsText from "./globe-dots.txt?raw";

export const SERVER = { lat: 51.5072, lon: -0.1276 };
const DOTS: number[] = dotsText.split(/[;,]/).map(Number).filter((n) => !Number.isNaN(n));

type V3 = [number, number, number];
const rad = (d: number): number => (d * Math.PI) / 180;
const deg = (r: number): number => (r * 180) / Math.PI;
const toV = (lat: number, lon: number): V3 => [Math.cos(rad(lat)) * Math.cos(rad(lon)), Math.cos(rad(lat)) * Math.sin(rad(lon)), Math.sin(rad(lat))];
const latLon = (v: V3): [number, number] => [deg(Math.asin(v[2] / Math.hypot(...v))), deg(Math.atan2(v[1], v[0]))];
function slerp(a: V3, b: V3, t: number): V3 {
  const dot = Math.min(1, Math.max(-1, a[0] * b[0] + a[1] * b[1] + a[2] * b[2]));
  const w = Math.acos(dot);
  if (w < 1e-6) return a;
  const s = Math.sin(w);
  const k1 = Math.sin((1 - t) * w) / s;
  const k2 = Math.sin(t * w) / s;
  return [a[0] * k1 + b[0] * k2, a[1] * k1 + b[1] * k2, a[2] * k1 + b[2] * k2];
}

export function distanceKm(lat1: number, lon1: number, lat2: number, lon2: number): number {
  const c = Math.sin(rad(lat1)) * Math.sin(rad(lat2)) + Math.cos(rad(lat1)) * Math.cos(rad(lat2)) * Math.cos(rad(lon2 - lon1));
  return Math.round(6371 * Math.acos(Math.min(1, Math.max(-1, c))));
}

/** Live map: dotted globe (Natural Earth land, public domain) with an animated route to London. */
export function Globe({ home, connected, size = 220, frozen }: { home: { lat: number; lon: number } | null; connected: boolean; size?: number; frozen?: number }): ReactElement {
  const ref = useRef<HTMLCanvasElement>(null);
  useEffect(() => {
    const canvas = ref.current;
    if (!canvas) return;
    const ctx = canvas.getContext("2d");
    if (!ctx) return;
    const dpr = window.devicePixelRatio || 1;
    canvas.width = size * dpr;
    canvas.height = size * dpr;
    ctx.scale(dpr, dpr);
    const styles = getComputedStyle(canvas);
    const mint = styles.getPropertyValue("--mint").trim() || "#8cf5d2";
    const violet = styles.getPropertyValue("--violet").trim() || "#a78bfa";
    const reduced = window.matchMedia("(prefers-reduced-motion: reduce)").matches;
    const mid = home ? latLon(slerp(toV(home.lat, home.lon), toV(SERVER.lat, SERVER.lon), 0.5)) : [SERVER.lat, SERVER.lon];
    const started = performance.now();
    let raf = 0;
    const draw = (now: number): void => {
      const elapsed = frozen !== undefined ? frozen : (now - started) / 1000;
      const spin = connected ? Math.sin(elapsed / 9) * 7 : (elapsed * 6) % 360;
      const lat0 = rad(Math.max(-60, Math.min(60, mid[0] - 12)));
      const lon0 = rad(mid[1] + (reduced && frozen === undefined ? 0 : spin));
      const r = (size / 2) * 0.9;
      const cx = size / 2;
      const cy = size / 2;
      const project = (lat: number, lon: number, lift = 1): [number, number, number] => {
        const la = rad(lat);
        const lo = rad(lon) - lon0;
        const x = Math.cos(la) * Math.sin(lo);
        const y = Math.cos(lat0) * Math.sin(la) - Math.sin(lat0) * Math.cos(la) * Math.cos(lo);
        const z = Math.sin(lat0) * Math.sin(la) + Math.cos(lat0) * Math.cos(la) * Math.cos(lo);
        return [cx + x * r * lift, cy - y * r * lift, z];
      };
      ctx.clearRect(0, 0, size, size);
      const glow = ctx.createRadialGradient(cx, cy, r * 0.7, cx, cy, r * 1.15);
      glow.addColorStop(0, `${mint}33`);
      glow.addColorStop(1, "transparent");
      ctx.fillStyle = glow;
      ctx.beginPath(); ctx.arc(cx, cy, r * 1.15, 0, Math.PI * 2); ctx.fill();
      const sphere = ctx.createRadialGradient(cx - r * 0.3, cy - r * 0.35, r * 0.1, cx, cy, r * 1.3);
      sphere.addColorStop(0, "#1a2040");
      sphere.addColorStop(1, "#0a0c18");
      ctx.fillStyle = sphere;
      ctx.beginPath(); ctx.arc(cx, cy, r, 0, Math.PI * 2); ctx.fill();
      ctx.strokeStyle = `${mint}59`;
      ctx.lineWidth = 1;
      ctx.stroke();
      for (let i = 0; i + 1 < DOTS.length; i += 2) {
        const [x, y, z] = project(DOTS[i], DOTS[i + 1]);
        if (z <= 0) continue;
        ctx.fillStyle = `rgba(207,211,255,${0.15 + 0.6 * z})`;
        ctx.beginPath(); ctx.arc(x, y, (r / 95) * (0.7 + 0.5 * z), 0, Math.PI * 2); ctx.fill();
      }
      const [sx, sy, sz] = project(SERVER.lat, SERVER.lon);
      if (home && connected) {
        const a = toV(home.lat, home.lon);
        const b = toV(SERVER.lat, SERVER.lon);
        const km = distanceKm(home.lat, home.lon, SERVER.lat, SERVER.lon);
        const height = 0.06 + Math.min(0.3, km / 20000);
        const pts: Array<[number, number, number]> = [];
        for (let k = 0; k <= 48; k += 1) {
          const f = k / 48;
          const [la, lo] = latLon(slerp(a, b, f));
          pts.push(project(la, lo, 1 + height * Math.sin(Math.PI * f)));
        }
        const grad = ctx.createLinearGradient(pts[0][0], pts[0][1], sx, sy);
        grad.addColorStop(0, violet);
        grad.addColorStop(1, mint);
        ctx.lineCap = "round";
        ctx.strokeStyle = `${mint}2e`;
        ctx.lineWidth = r / 18;
        ctx.beginPath(); pts.forEach(([x, y], k) => (k ? ctx.lineTo(x, y) : ctx.moveTo(x, y))); ctx.stroke();
        ctx.strokeStyle = grad;
        ctx.lineWidth = r / 55;
        ctx.stroke();
        const t = reduced && frozen === undefined ? 0.6 : (elapsed / 2.2) % 1;
        for (let tail = 0; tail < 6; tail += 1) {
          const f = Math.max(0, Math.min(1, t - tail * 0.025));
          const [x, y] = pts[Math.round(f * 48)];
          ctx.fillStyle = `rgba(255,255,255,${0.9 - tail * 0.14})`;
          ctx.beginPath(); ctx.arc(x, y, (r / 38) * (1 - tail * 0.12), 0, Math.PI * 2); ctx.fill();
        }
        const [ux, uy] = pts[0];
        ctx.fillStyle = violet;
        ctx.beginPath(); ctx.arc(ux, uy, r / 30, 0, Math.PI * 2); ctx.fill();
        ctx.fillStyle = "#fff";
        ctx.beginPath(); ctx.arc(ux, uy, r / 70, 0, Math.PI * 2); ctx.fill();
      }
      if (sz > 0) {
        const p = (elapsed / 1.6) % 1;
        const color = connected ? mint : "#9ea0b4";
        ctx.strokeStyle = color;
        ctx.globalAlpha = (1 - p) * 0.7;
        ctx.lineWidth = 2;
        ctx.beginPath(); ctx.arc(sx, sy, r / 16 + (r / 6) * p, 0, Math.PI * 2); ctx.stroke();
        ctx.globalAlpha = 1;
        ctx.fillStyle = color;
        ctx.beginPath(); ctx.arc(sx, sy, r / 24, 0, Math.PI * 2); ctx.fill();
        ctx.fillStyle = "#fff";
        ctx.beginPath(); ctx.arc(sx, sy, r / 60, 0, Math.PI * 2); ctx.fill();
      }
      if (frozen === undefined) raf = requestAnimationFrame(draw);
    };
    raf = requestAnimationFrame(draw);
    return () => cancelAnimationFrame(raf);
  }, [home?.lat, home?.lon, connected, size, frozen]);
  return <canvas ref={ref} style={{ width: size, height: size }} role="img" aria-label={connected ? "Map: your route to London" : "Map: London server"} />;
}
