#!/usr/bin/env python3
"""Unit tests for the invite API. No Docker, no wg-easy."""

from __future__ import annotations

import json
import tempfile
import threading
import unittest
import urllib.request
from http.server import ThreadingHTTPServer
from pathlib import Path

import app as api


SAMPLE_CONF = """[Interface]
PrivateKey = AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAEE=
Address = 10.8.0.2/24
DNS = 10.8.0.1

[Peer]
PublicKey = AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAEI=
AllowedIPs = 0.0.0.0/0, ::/0
Endpoint = 203.0.113.10:51820
PersistentKeepalive = 25
"""


class FakeWg:
    def __init__(self) -> None:
        self.created: list[str] = []
        self.deleted: list[str] = []
        self.fail_create = False
        self.fail_config = False

    def create(self, name: str) -> str:
        if self.fail_create:
            raise api.WgEasyError("wg-easy is down")
        self.created.append(name)
        return str(len(self.created))

    def configuration(self, client_id: str) -> str:
        if self.fail_config:
            raise api.WgEasyError("no config")
        return SAMPLE_CONF

    def delete(self, client_id: str) -> None:
        self.deleted.append(client_id)

    def enroll(self, name: str, public_key: str) -> dict:
        self.created.append(name)
        return {
            "address": "10.8.0.5/32",
            "dns": "10.8.0.1",
            "serverPublicKey": "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAE=",
            "presharedKey": "",
            "endpoint": "203.0.113.10:51820",
            "allowedIps": "0.0.0.0/0, ::/0",
            "persistentKeepalive": 25,
            "mtu": 1420,
            "clientId": str(len(self.created)),
        }

    def configuration(self, client_id: str) -> str:
        if self.fail_config:
            raise api.WgEasyError("no config")
        return SAMPLE_CONF.replace("10.8.0.2/24", "10.8.0.5/32")


class InviteApiTest(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp = tempfile.TemporaryDirectory()
        self.settings = api.Settings(
            wg_easy_url="http://wg-easy:51821",
            wg_easy_username="ghost",
            wg_easy_password="secret",
            admin_token="admin-token",
            public_host="203.0.113.10",
            public_api_port=8443,
            wg_port=51820,
            server_name="GhostVPN London",
            cert_sha256="ab" * 32,
            data_path=Path(self.tmp.name) / "invites.json",
        )
        self.store = api.InviteStore(self.settings.data_path)
        self.wg = FakeWg()
        self.app = api.App(self.settings, self.store, self.wg, limiter=api.RateLimiter(limit=100))

    def tearDown(self) -> None:
        self.tmp.cleanup()

    def admin(self, method: str, path: str, body: bytes = b"") -> tuple[int, dict]:
        return self.app.handle(method, path, {"Authorization": "Bearer admin-token"}, body, "127.0.0.1")

    def test_health_and_unauthorized(self) -> None:
        status, payload = self.app.handle("GET", "/v1/health", {}, b"", "1.1.1.1")
        self.assertEqual(status, 200)
        self.assertTrue(payload["ok"])
        status, payload = self.app.handle("GET", "/v1/admin/invites", {}, b"", "1.1.1.1")
        self.assertEqual(status, 401)

    def test_redeem_once_and_reject_reuse(self) -> None:
        status, created = self.admin(
            "POST",
            "/v1/admin/invites",
            b'{"label":"Sam phone","maxUses":1,"expiresInDays":7}',
        )
        self.assertEqual(status, 200)
        self.assertIn("ghostvpn://import?", created["invite"])
        self.assertIn("pin=" + "ab" * 32, created["invite"])
        code = created["code"]
        status, redeemed = self.app.handle(
            "POST",
            "/v1/redeem",
            {},
            f'{{"code":"{code}","deviceName":"Pixel"}}'.encode(),
            "203.0.113.50",
        )
        self.assertEqual(status, 200)
        self.assertIn("[Interface]", redeemed["config"])
        self.assertEqual(redeemed["serverName"], "GhostVPN London")
        self.assertEqual(self.wg.created, ["Sam-phone-Pixel"])
        status, again = self.app.handle(
            "POST",
            "/v1/redeem",
            {},
            f'{{"code":"{code}","deviceName":"Pixel"}}'.encode(),
            "203.0.113.50",
        )
        self.assertEqual(status, 410)
        self.assertEqual(again["error"], "invite_used")

    def test_failed_provision_does_not_consume(self) -> None:
        _, created = self.admin("POST", "/v1/admin/invites", b'{"label":"Ada","maxUses":1}')
        self.wg.fail_config = True
        status, payload = self.app.handle(
            "POST",
            "/v1/redeem",
            {},
            f'{{"code":"{created["code"]}","deviceName":"laptop"}}'.encode(),
            "10.0.0.8",
        )
        self.assertEqual(status, 502)
        self.assertEqual(self.wg.deleted, ["1"])
        self.wg.fail_config = False
        status, payload = self.app.handle(
            "POST",
            "/v1/redeem",
            {},
            f'{{"code":"{created["code"]}","deviceName":"laptop"}}'.encode(),
            "10.0.0.8",
        )
        self.assertEqual(status, 200, payload)

    def test_bad_code_and_revoke(self) -> None:
        status, payload = self.app.handle(
            "POST", "/v1/redeem", {}, b'{"code":"NOPE"}', "10.0.0.9"
        )
        self.assertEqual(payload["error"], "invite_invalid")
        _, created = self.admin("POST", "/v1/admin/invites", b'{"label":"Mo","maxUses":2,"expiresInDays":0}')
        status, _ = self.admin("DELETE", f"/v1/admin/invites/{created['code']}")
        self.assertEqual(status, 200)
        status, payload = self.app.handle(
            "POST",
            "/v1/redeem",
            {},
            f'{{"code":"{created["code"]}"}}'.encode(),
            "10.0.0.9",
        )
        self.assertEqual(payload["error"], "invite_invalid")

    def test_group_enrol_and_revoke(self) -> None:
        status, group = self.admin("POST", "/v1/admin/groups", b'{"label":"friends","maxDevices":2}')
        self.assertEqual(status, 200)
        code = group["code"]
        pubkey = "AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAE="
        body = json.dumps({"code": code, "deviceName": "Laptop", "publicKey": pubkey}).encode()
        status, session = self.app.handle("POST", "/v1/enroll", {}, body, "203.0.113.8")
        self.assertEqual(status, 200, session)
        self.assertNotIn("privateKey", session)
        self.assertEqual(session["address"], "10.8.0.5/32")
        self.assertEqual(self.wg.created, ["Laptop"])
        status, again = self.app.handle("POST", "/v1/enroll", {}, body, "203.0.113.8")
        self.assertEqual(status, 200, again)
        self.assertEqual(self.wg.created, ["Laptop"])
        status, _revoked = self.admin("DELETE", f"/v1/admin/groups/{code}")
        self.assertEqual(status, 200)
        status, denied = self.app.handle("POST", "/v1/enroll", {}, body, "203.0.113.9")
        self.assertEqual(denied["error"], "group_revoked")

    def test_rate_limit(self) -> None:
        limited = api.App(self.settings, self.store, self.wg, limiter=api.RateLimiter(limit=2, window=60))
        for _ in range(2):
            limited.handle("POST", "/v1/redeem", {}, b'{"code":"AAAA-BBBB-CCCC"}', "9.9.9.9")
        status, payload = limited.handle(
            "POST", "/v1/redeem", {}, b'{"code":"AAAA-BBBB-CCCC"}', "9.9.9.9"
        )
        self.assertEqual(status, 429)

    def test_http_server_health(self) -> None:
        self.settings.listen = "127.0.0.1"
        self.settings.listen_port = 0
        handler = api.make_handler(self.app)
        server = ThreadingHTTPServer(("127.0.0.1", 0), handler)
        port = server.server_address[1]
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        try:
            with urllib.request.urlopen(f"http://127.0.0.1:{port}/v1/health", timeout=3) as response:
                self.assertEqual(response.status, 200)
                self.assertIn(b"ghostvpn-api", response.read())
        finally:
            server.shutdown()


class DeviceAuthTest(unittest.TestCase):
    """X25519 + HMAC device signatures used for /v1/me and key-based admin."""

    def test_x25519_rfc7748_vector(self) -> None:
        k = bytes.fromhex("a546e36bf0527c9d3b16154b82465edd62144c0ac1fc5a18506a2244ba449ac4")
        u = bytes.fromhex("e6db6867583030db3594c1a424b15f7c726624ec26b3353b10a903a6d0ab1c4c")
        self.assertEqual(api.x25519(k, u).hex(), "c3da55379de9c6908e94ea4df28d084f32eccf03491c71f754b4075577a28552")

    def test_shared_secret_is_symmetric(self) -> None:
        import os as _os

        base = (9).to_bytes(32, "little")
        a, b = _os.urandom(32), _os.urandom(32)
        self.assertEqual(api.x25519(a, api.x25519(b, base)), api.x25519(b, api.x25519(a, base)))

    def test_signed_request_maps_to_client(self) -> None:
        import base64
        import os as _os
        import time

        base = (9).to_bytes(32, "little")
        server_priv, device_priv = _os.urandom(32), _os.urandom(32)
        server_pub = api.x25519(server_priv, base)
        device_pub = base64.b64encode(api.x25519(device_priv, base)).decode()
        if True:
            handler = object.__new__(api.App)
            handler._shared = {}
            handler._server_private_key = lambda: server_priv  # type: ignore[method-assign]
            handler._client_for_key = lambda key: "7" if key == device_pub else (_ for _ in ()).throw(api.ApiError(403, "unknown", "no"))  # type: ignore[method-assign]
            shared = api.x25519(device_priv, server_pub)
            stamp = str(int(time.time()))
            headers = {"X-Ghost-Key": device_pub, "X-Ghost-Time": stamp, "X-Ghost-Sig": api.device_signature(shared, "GET", "/v1/me", stamp)}
            self.assertEqual(handler._device(headers, "GET", "/v1/me"), "7")
            headers["X-Ghost-Sig"] = api.device_signature(shared, "POST", "/v1/me", stamp)
            with self.assertRaises(api.ApiError):
                handler._device(headers, "GET", "/v1/me")
            old = str(int(time.time()) - 900)
            headers = {"X-Ghost-Key": device_pub, "X-Ghost-Time": old, "X-Ghost-Sig": api.device_signature(shared, "GET", "/v1/me", old)}
            with self.assertRaises(api.ApiError):
                handler._device(headers, "GET", "/v1/me")


if __name__ == "__main__":
    unittest.main()
