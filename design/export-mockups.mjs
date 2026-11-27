#!/usr/bin/env node
/**
 * Render the gallery to PNG mockups with the system Chrome.
 * Usage: node design/export-mockups.mjs
 */
import { spawn } from "node:child_process";
import { mkdir, rm } from "node:fs/promises";
import path from "node:path";
import { fileURLToPath } from "node:url";

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)));
const repo = path.resolve(root, "..");
const outDir = path.join(root, "mockups", "png");
const chrome = process.env.CHROME || "/usr/bin/google-chrome";
const port = Number(process.env.MOCKUP_PORT || 47331);

const shots = [
  ["desktop", "connect", 1280, 800, "desktop-connect.png"],
  ["desktop", "connected", 1280, 800, "desktop-connected.png"],
  ["desktop", "settings", 1280, 800, "desktop-settings.png"],
  ["desktop", "add", 1280, 800, "desktop-add-server.png"],
  ["folded", "connect", 390, 844, "folded-connect.png"],
  ["folded", "connected", 390, 844, "folded-connected.png"],
  ["folded", "settings", 390, 844, "folded-settings.png"],
  ["folded", "add", 390, 844, "folded-add-server.png"],
  ["unfolded", "connect", 820, 984, "unfolded-connect.png"],
  ["unfolded", "connected", 820, 984, "unfolded-connected.png"],
  ["unfolded", "settings", 820, 984, "unfolded-settings.png"],
  ["unfolded", "add", 820, 984, "unfolded-add-server.png"],
];

function run(cmd, args) {
  return new Promise((resolve, reject) => {
    const child = spawn(cmd, args, { stdio: "inherit" });
    child.on("exit", (code) => (code === 0 ? resolve() : reject(new Error(`${cmd} exited ${code}`))));
  });
}

const server = spawn("python3", ["-m", "http.server", String(port), "--bind", "127.0.0.1"], {
  cwd: root,
  stdio: "ignore",
});

function sleep(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

try {
  await sleep(400);
  await mkdir(outDir, { recursive: true });
  for (const [layout, screen, width, height, name] of shots) {
    const url = `http://127.0.0.1:${port}/mockups/gallery.html?layout=${layout}&screen=${screen}`;
    const dest = path.join(outDir, name);
    await rm(dest, { force: true });
    await run(chrome, [
      "--headless=new",
      "--disable-gpu",
      "--hide-scrollbars",
      "--force-device-scale-factor=2",
      "--default-background-color=00000000",
      `--window-size=${width},${height}`,
      "--virtual-time-budget=2500",
      `--screenshot=${dest}`,
      url,
    ]);
    console.log("wrote", path.relative(repo, dest));
  }
} finally {
  server.kill("SIGTERM");
}
