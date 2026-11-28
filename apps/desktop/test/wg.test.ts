import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import fs from "node:fs";
import https from "node:https";
import os from "node:os";
import path from "node:path";
import test from "node:test";
import { certificatePin, requestPinned } from "../src/main/invite";
import { allowedIpsExcluding, formatBytes, gatewayFrom, looksLikeInvite, parseInvite, parseWebInvite, parseWgConfig } from "../src/shared/wg";

const SAMPLE = `[Interface]
PrivateKey = AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAEE=
Address = 10.8.0.2/24
DNS = 10.8.0.1

[Peer]
PublicKey = AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAEI=
AllowedIPs = 0.0.0.0/0, ::/0
Endpoint = 203.0.113.10:51820
PersistentKeepalive = 25
`;

test("parses an invite link out of a pasted message", () => {
  const text = "hi sam\nghostvpn://import?host=vpn.example.com&port=8443&code=ABCD-EFGH-JKLM&pin=" + "ab".repeat(32);
  const invite = parseInvite(text);
  assert.ok(invite);
  assert.equal(invite.host, "vpn.example.com");
  assert.equal(invite.port, 8443);
  assert.equal(invite.code, "ABCD-EFGH-JKLM");
  assert.equal(parseInvite("not a link"), null);
  assert.equal(parseInvite("ghostvpn://import?host=vpn.example.com&port=8443&code=nope&pin=aa"), null);
});

test("reads a wireguard config and the tunnel gateway", () => {
  const parsed = parseWgConfig(SAMPLE);
  assert.equal(parsed.valid, true);
  assert.equal(parsed.gateway, "10.8.0.1");
  assert.equal(parsed.endpointHost, "203.0.113.10");
  assert.equal(parsed.endpointPort, 51820);
  assert.equal(parsed.fullTunnel, true);
  assert.equal(parsed.dns, "10.8.0.1");
  assert.equal(gatewayFrom("10.8.0.2/24"), "10.8.0.1");
  // wg-easy gives /32 addresses; the ping target must still be the server, not ourselves.
  assert.equal(gatewayFrom("10.8.0.5/32"), "10.8.0.1");
  assert.equal(formatBytes(1536), "1.5 KB");
  assert.equal(formatBytes(null), "—");
});

test("refuses a server whose certificate pin does not match", async () => {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), "ghostvpn-"));
  const key = path.join(dir, "key.pem");
  const cert = path.join(dir, "cert.pem");
  execFileSync("openssl", [
    "req",
    "-x509",
    "-newkey",
    "rsa:2048",
    "-keyout",
    key,
    "-out",
    cert,
    "-days",
    "1",
    "-nodes",
    "-subj",
    "/CN=GhostVPN",
    "-addext",
    "subjectAltName=IP:127.0.0.1",
  ]);
  const der = path.join(dir, "cert.der");
  execFileSync("openssl", ["x509", "-in", cert, "-outform", "DER", "-out", der]);
  const pin = certificatePin(fs.readFileSync(der));
  const server = https.createServer({ key: fs.readFileSync(key), cert: fs.readFileSync(cert) }, (req, res) => {
    res.setHeader("Content-Type", "application/json");
    res.end(JSON.stringify({ config: SAMPLE, serverName: "GhostVPN London" }));
  });
  await new Promise<void>((resolve) => server.listen(0, "127.0.0.1", () => resolve()));
  const address = server.address();
  if (!address || typeof address === "string") throw new Error("no port");
  const invite = {
    host: "127.0.0.1",
    port: address.port,
    code: "ABCD-EFGH-JKLM",
    pin,
  };
  try {
    const ok = await requestPinned(invite, "test");
    assert.match(ok.config, /\[Interface\]/);
    await assert.rejects(requestPinned({ ...invite, pin: "ab".repeat(32) }, "test"), /doesn't match/);
  } finally {
    server.close();
  }
});

test("split tunnel excludes ranges but keeps the tunnel subnet", () => {
  assert.deepEqual(allowedIpsExcluding([]), ["0.0.0.0/0"]);
  const list = allowedIpsExcluding(["192.168.0.0/16", "8.8.8.8"]);
  assert.ok(!list.includes("0.0.0.0/0"));
  assert.ok(list.includes("10.8.0.0/24") || list.some((c) => c.startsWith("10.0.0.0/")));
  assert.ok(!list.some((c) => c.startsWith("192.168.")));
  assert.ok(list.includes("8.8.8.9/32"));
  assert.ok(list.length < 60);
  // Excluding everything still keeps the tunnel's own subnet.
  assert.deepEqual(allowedIpsExcluding(["0.0.0.0/0"]), ["10.8.0.0/24"]);
});

test("reads the one-tap https invite link", () => {
  assert.equal(parseWebInvite("Join me: https://vpn.example.test/i/k7qx-2m9d-ht4p thanks"), "K7QX-2M9D-HT4P");
  assert.equal(parseWebInvite("https://vpn.example.test:443/i/K7QX-2M9D-HT4P"), "K7QX-2M9D-HT4P");
  assert.equal(parseWebInvite("http://vpn.example.test/i/K7QX-2M9D-HT4P"), null);
  assert.equal(parseWebInvite("https://vpn.example.test/i/short"), null);
  assert.equal(looksLikeInvite("https://vpn.example.test/i/K7QX-2M9D-HT4P"), true);
  assert.equal(looksLikeInvite("just some copied text"), false);
});
