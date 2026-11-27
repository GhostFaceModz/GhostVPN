#!/usr/bin/env python3
"""Tests for config rendering. Needs openssl and python3-bcrypt."""

from __future__ import annotations

import subprocess
import tempfile
import unittest
from pathlib import Path

import render_config


REPO = Path(__file__).resolve().parents[1]


class RenderTest(unittest.TestCase):
    def setUp(self) -> None:
        self.tmp = tempfile.TemporaryDirectory()
        self.prefix = Path(self.tmp.name) / "ghostvpn"

    def tearDown(self) -> None:
        self.tmp.cleanup()

    def render(self, **kwargs: object) -> dict[str, str]:
        argv = [
            "--prefix",
            str(self.prefix),
            "--host",
            str(kwargs.get("host", "203.0.113.10")),
            "--repo",
            str(REPO),
            "--ui-user",
            "ghost",
            "--server-name",
            "GhostVPN London",
        ]
        if kwargs.get("rotate"):
            argv.append("--rotate")
        return render_config.render(render_config.build_parser().parse_args(argv))

    def test_writes_a_runnable_tree(self) -> None:
        result = self.render()
        env = render_config.parse_env(self.prefix / ".env")
        wg = render_config.parse_env(self.prefix / "secrets" / "wg-easy.env")
        api = render_config.parse_env(self.prefix / "secrets" / "api.env")
        self.assertEqual(env["WG_HOST"], "203.0.113.10")
        self.assertEqual(env["WG_PORT"], "51820")
        self.assertEqual(wg["INIT_HOST"], "203.0.113.10")
        self.assertEqual(wg["INIT_DNS"], "10.8.0.1")
        self.assertEqual(wg["INIT_IPV4_CIDR"], "10.8.0.0/24")
        self.assertEqual(wg["INIT_IPV6_CIDR"], "fd00:8::/64")
        self.assertEqual(api["PUBLIC_HOST"], "203.0.113.10")
        self.assertEqual(api["CERT_SHA256"], result["fingerprint"])
        self.assertEqual(len(result["fingerprint"]), 64)
        yaml = (self.prefix / "adguard" / "conf" / "AdGuardHome.yaml").read_text(encoding="utf-8")
        self.assertIn("0.0.0.0", yaml)
        self.assertIn("filter_1.txt", yaml)
        self.assertIn("filter_3.txt", yaml)
        self.assertIn("$2", yaml)
        self.assertNotIn("__PASSWORD_HASH__", yaml)
        oracle = (self.prefix / "ORACLE-SECURITY-LIST.txt").read_text(encoding="utf-8")
        self.assertIn("51820", oracle)
        self.assertIn("51821", oracle)
        self.assertIn("8443", oracle)
        self.assertTrue((self.prefix / "api" / "app.py").exists())
        self.assertTrue((self.prefix / "docker-compose.yml").exists())
        # The cert really is for this IP and for localhost, so the invite CLI can talk to it.
        text = subprocess.check_output(
            ["openssl", "x509", "-in", str(self.prefix / "secrets" / "server.crt"), "-noout", "-ext", "subjectAltName"],
            text=True,
        )
        self.assertIn("IP Address:203.0.113.10", text)
        self.assertIn("IP Address:127.0.0.1", text)
        mode = (self.prefix / "secrets" / "server.key").stat().st_mode & 0o777
        self.assertEqual(mode, 0o600)

    def test_second_run_keeps_the_password_and_pin(self) -> None:
        first = self.render()
        second = self.render()
        self.assertEqual(first["ui_password"], second["ui_password"])
        self.assertEqual(first["fingerprint"], second["fingerprint"])
        self.assertEqual(first["api_token"], second["api_token"])

    def test_rejects_a_placeholder_host(self) -> None:
        with self.assertRaises(render_config.RenderError):
            self.render(host="REPLACE_WITH_PUBLIC_IP_OR_DNS")
        with self.assertRaises(render_config.RenderError):
            self.render(host="127.0.0.1")
        with self.assertRaises(render_config.RenderError):
            self.render(host="not a host")

    def test_dns_name_is_allowed(self) -> None:
        result = self.render(host="vpn.example.com")
        self.assertEqual(result["host"], "vpn.example.com")
        wg = render_config.parse_env(self.prefix / "secrets" / "wg-easy.env")
        self.assertEqual(wg["INIT_HOST"], "vpn.example.com")


if __name__ == "__main__":
    unittest.main()
