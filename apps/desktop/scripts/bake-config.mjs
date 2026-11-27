import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const root = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "../../..");
const source = JSON.parse(fs.readFileSync(path.join(root, "ghostvpn.config.json"), "utf8"));
const enroll = process.env.GHOSTVPN_ENROLL_URL || "";
let host = process.env.GHOSTVPN_HOST || source.host;
let port = Number(source.port || 8443);
if (enroll) {
  const url = new URL(enroll);
  host = url.hostname;
  port = Number(url.port || (url.protocol === "https:" ? 443 : 80));
}
const baked = {
  host,
  port,
  groupCode: process.env.GHOSTVPN_GROUP_CODE || source.groupCode,
  certPin: (process.env.GHOSTVPN_CERT_PIN || source.certPin || "").replace(/:/g, "").toLowerCase(),
  serverName: source.serverName || "London",
  location: source.location || "London, United Kingdom",
  countryCode: source.countryCode || "GB",
};
const ts = `/** Generated from ghostvpn.config.json. Rebuild after changing the server. */\nexport const BAKED = ${JSON.stringify(baked, null, 2)} as const;\n\nexport function serverReady(config: typeof BAKED = BAKED): boolean {\n  return (\n    Boolean(config.host) &&\n    !config.host.includes("example.invalid") &&\n    !config.groupCode.includes("PLACEHOLDER") &&\n    /^[a-f0-9]{64}$/.test(config.certPin)\n  );\n}\n`;
fs.writeFileSync(path.join(path.dirname(fileURLToPath(import.meta.url)), "../src/shared/baked.ts"), ts);
const androidAssets = path.join(root, "apps/android/app/src/main/assets");
fs.mkdirSync(androidAssets, { recursive: true });
fs.writeFileSync(path.join(androidAssets, "ghostvpn.config.json"), JSON.stringify(baked, null, 2) + "\n");
console.log("baked", baked.host);
