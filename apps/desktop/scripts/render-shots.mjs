// Renders the built desktop UI with headless Chrome: still screenshots for
// each ?preview= screen, and frame-exact connect / disconnect recordings.
// Usage: node scripts/render-shots.mjs <outDir>
import { spawn } from "node:child_process";
import fs from "node:fs";
import path from "node:path";

const out = path.resolve(process.argv[2] || "shots");
fs.mkdirSync(out, { recursive: true });
const index = path.resolve("dist/renderer/index.html");
const port = 9333;
const chrome = spawn("google-chrome", [
  "--headless=new", `--remote-debugging-port=${port}`, "--no-sandbox", "--disable-gpu", "--hide-scrollbars",
  "--allow-file-access-from-files", "--force-device-scale-factor=2", "--user-data-dir=/tmp/gv-chrome", "about:blank",
], { stdio: "ignore" });
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function target() {
  for (let i = 0; i < 50; i++) {
    try {
      const list = await (await fetch(`http://127.0.0.1:${port}/json`)).json();
      const page = list.find((t) => t.type === "page");
      if (page) return page.webSocketDebuggerUrl;
    } catch {}
    await sleep(200);
  }
  throw new Error("chrome did not start");
}

const ws = new WebSocket(await target());
await new Promise((r) => ws.addEventListener("open", r));
let id = 0;
const pending = new Map();
const events = [];
ws.addEventListener("message", (msg) => {
  const data = JSON.parse(msg.data);
  if (data.id && pending.has(data.id)) {
    pending.get(data.id)(data);
    pending.delete(data.id);
  } else events.push(data);
});
const send = (method, params = {}) => new Promise((resolve, reject) => {
  const n = ++id;
  pending.set(n, (d) => (d.error ? reject(new Error(`${method}: ${d.error.message}`)) : resolve(d.result)));
  ws.send(JSON.stringify({ id: n, method, params }));
});
const evaluate = async (expression) => (await send("Runtime.evaluate", { expression, awaitPromise: true, returnByValue: true })).result.value;

await send("Page.enable");
await send("Emulation.setDeviceMetricsOverride", { width: 1100, height: 760, deviceScaleFactor: 2, mobile: false });

async function open(query) {
  await send("Page.navigate", { url: `file://${index}?${query}` });
  await sleep(900);
  await evaluate("document.fonts.ready.then(() => true)");
  await evaluate("Promise.all([...document.images].map(i => i.decode().catch(() => null))).then(() => true)");
  await sleep(300);
}
async function shot(file, clip) {
  const { data } = await send("Page.captureScreenshot", { format: "png", ...(clip ? { clip: { ...clip, scale: 1 } } : {}) });
  fs.writeFileSync(file, Buffer.from(data, "base64"));
}

for (const name of ["home", "home-off", "stats", "invite", "admin", "settings", "servers", "split", "profile", "peer", "lock", "ember", "ice", "welcome", "reconnecting", "update",
  "dns", "schedule", "backup", "achievements", "peer-paused", "overlay",
  "join", "tools", "tools-link", "tools-wifi", "tools-breach", "tools-boost"]) {
  await open(`preview=${name}`);
  await evaluate("document.getAnimations().forEach(a => { a.pause(); a.currentTime = 2600; }); true");
  await sleep(100);
  await shot(path.join(out, `desktop-${name}.png`));
  console.log("shot", name);
}
// The lower half of the longer pages.
for (const name of ["home", "settings", "admin"]) {
  await open(`preview=${name}`);
  await evaluate("document.getAnimations().forEach(a => { a.pause(); a.currentTime = 2600; }); const p = document.querySelector('.panel'); p.scrollTop = p.scrollHeight; true");
  await sleep(150);
  await shot(path.join(out, `desktop-${name}-more.png`));
  console.log("shot", name, "more");
}

// Frame-exact animation capture: pause every animation and set its clock.
const driver = `
window.__born = new WeakMap();
window.__frame = async (t, stepIndex) => {
  if (stepIndex !== null) {
    window.__step(stepIndex);
    await new Promise(r => requestAnimationFrame(() => requestAnimationFrame(r)));
  }
  for (const a of document.getAnimations()) {
    if (!window.__born.has(a)) window.__born.set(a, t);
    a.pause();
    a.currentTime = Math.max(0, t - window.__born.get(a));
  }
  await new Promise(r => requestAnimationFrame(r));
  return true;
};
true`;
for (const kind of ["connect", "disconnect", "nav"]) {
  await open(`preview=home&anim=${kind}`);
  await evaluate(driver);
  const steps = await evaluate("window.__steps");
  const dir = path.join(out, `desktop-frames-${kind}`);
  fs.rmSync(dir, { recursive: true, force: true });
  fs.mkdirSync(dir);
  const total = kind === "connect" ? 3000 : kind === "nav" ? 3900 : 1800;
  let next = 1;
  const rect = kind === "nav"
    ? { x: 0, y: 0, width: 1100, height: 760 }
    : await evaluate("(() => { const r = document.querySelector('.left').getBoundingClientRect(); return { x: r.x - 20, y: r.y - 10, width: r.width + 40, height: 480 }; })()");
  for (let f = 0, t = 0; t <= total; f++, t += 1000 / 30) {
    let step = null;
    if (next < steps.length && t >= steps[next]) step = next++;
    await evaluate(`window.__frame(${t}, ${step})`);
    await shot(path.join(dir, `${String(f).padStart(3, "0")}.png`), rect);
  }
  console.log("frames", kind);
}
ws.close();
chrome.kill();
