#!/usr/bin/env python3
"""GhostVPN invite API.

Friends redeem a one-time-ish invite code. This service asks wg-easy to create
a WireGuard client and returns that client's config. It does not speak the
WireGuard protocol itself.

wg-easy (v15) endpoints used, with HTTP Basic auth:

  POST /api/client                      {"name": "..."} -> {"clientId": ...}
  GET  /api/client/{id}/configuration   text/plain WireGuard config
  DELETE /api/client/{id}
"""

from __future__ import annotations

import base64
from datetime import datetime
import hashlib
import hmac
import json
import os
import re
import secrets
import sqlite3
import threading
import time
import urllib.error
import urllib.request
from dataclasses import dataclass
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from typing import Any, Callable
from urllib.parse import quote, urlparse

CODE_RE = re.compile(r"^[A-Z0-9]{4}(?:-[A-Z0-9]{4}){2}$")
GROUP_RE = re.compile(r"^[A-Z0-9]{4}(?:-[A-Z0-9]{4}){3}$")
PUBKEY_RE = re.compile(r"^[A-Za-z0-9+/]{42}={0,2}$")
ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
NAME_RE = re.compile(r"[^A-Za-z0-9._-]+")
MAX_BODY = 8192
VERSION = "1.7.1"
AVATARS = {"ghost", "reaper", "skull", "bat", "moon", "flame", "bolt", "star", "crown", "gem", "cat", "fox"}


class ApiError(Exception):
    def __init__(self, status: int, code: str, message: str) -> None:
        super().__init__(message)
        self.status = status
        self.code = code
        self.message = message


class WgEasyError(ApiError):
    def __init__(self, message: str) -> None:
        super().__init__(502, "wireguard_unavailable", message)


@dataclass
class Settings:
    wg_easy_url: str
    wg_easy_username: str
    wg_easy_password: str
    admin_token: str
    public_host: str
    public_api_port: int
    wg_port: int
    server_name: str
    cert_sha256: str
    data_path: Path
    wg_db_path: Path = Path("/wireguard/wg-easy.db")
    bootstrap_group_code: str = ""
    listen: str = "0.0.0.0"
    listen_port: int = 8080
    adguard_url: str = ""
    adguard_username: str = ""
    adguard_password: str = ""
    auto_admin_names: str = ""
    profiles_path: Path = Path("/data/profiles.json")
    # Public https host for one-tap invite links (a real certificate, port 443).
    invite_web_host: str = ""
    # SHA-256 of the app signing certificate, for Android app links (assetlinks.json).
    app_cert_sha256: str = ""
    github_repo: str = "GhostFaceModz/GhostVPN"

    @classmethod
    def from_env(cls) -> "Settings":
        def need(name: str) -> str:
            value = os.environ.get(name, "").strip()
            if not value:
                raise SystemExit(f"missing environment variable {name}")
            return value

        return cls(
            wg_easy_url=need("WG_EASY_URL").rstrip("/"),
            wg_easy_username=need("WG_EASY_USERNAME"),
            wg_easy_password=need("WG_EASY_PASSWORD"),
            admin_token=need("ADMIN_TOKEN"),
            public_host=need("PUBLIC_HOST"),
            public_api_port=int(os.environ.get("PUBLIC_API_PORT", "8443")),
            wg_port=int(os.environ.get("WG_PORT", "51820")),
            server_name=os.environ.get("SERVER_NAME", "GhostVPN").strip() or "GhostVPN",
            cert_sha256=os.environ.get("CERT_SHA256", "").strip().lower(),
            data_path=Path(os.environ.get("DATA_PATH", "/data/invites.json")),
            wg_db_path=Path(os.environ.get("WG_DB_PATH", "/wireguard/wg-easy.db")),
            bootstrap_group_code=os.environ.get("BOOTSTRAP_GROUP_CODE", "").strip().upper(),
            listen=os.environ.get("LISTEN", "0.0.0.0"),
            listen_port=int(os.environ.get("LISTEN_PORT", "8080")),
            adguard_url=os.environ.get("ADGUARD_URL", "").strip().rstrip("/"),
            adguard_username=os.environ.get("ADGUARD_USERNAME", "").strip(),
            adguard_password=os.environ.get("ADGUARD_PASSWORD", "").strip(),
            auto_admin_names=os.environ.get("AUTO_ADMIN_NAMES", "").strip(),
            profiles_path=Path(os.environ.get("PROFILES_PATH", "/data/profiles.json")),
            invite_web_host=os.environ.get("INVITE_WEB_HOST", "").strip().lower(),
            app_cert_sha256=os.environ.get("APP_CERT_SHA256", "").strip().upper(),
            github_repo=os.environ.get("GITHUB_REPO", "GhostFaceModz/GhostVPN").strip(),
        )


def new_code() -> str:
    groups = []
    for _ in range(3):
        groups.append("".join(secrets.choice(ALPHABET) for _ in range(4)))
    return "-".join(groups)


def new_group_code() -> str:
    return "-".join("".join(secrets.choice(ALPHABET) for _ in range(4)) for _ in range(4))


def valid_public_key(value: str) -> bool:
    try:
        raw = base64.b64decode(value, validate=True)
    except Exception:
        return False
    return len(raw) == 32


def code_hash(code: str) -> str:
    return hashlib.sha256(code.encode("utf-8")).hexdigest()


def safe_name(value: str, fallback: str) -> str:
    cleaned = NAME_RE.sub("-", value.strip())
    cleaned = re.sub(r"-{2,}", "-", cleaned).strip("-")
    return (cleaned or fallback)[:24]


def invite_link(settings: Settings, code: str) -> str:
    pin = settings.cert_sha256
    return (
        f"ghostvpn://import?host={settings.public_host}"
        f"&port={settings.public_api_port}"
        f"&code={code}"
        f"&pin={pin}"
    )


def invite_web_url(settings: Settings, code: str) -> str:
    """The https one-tap link, or "" when no public host is configured."""
    if not settings.invite_web_host:
        return ""
    return f"https://{settings.invite_web_host}/i/{code}"


class InviteStore:
    def __init__(self, path: Path) -> None:
        self.path = path
        self._lock = threading.Lock()
        self._invites: list[dict[str, Any]] = []
        self._groups: list[dict[str, Any]] = []
        self._load()

    def _load(self) -> None:
        if not self.path.exists():
            self._invites = []
            self._groups = []
            return
        data = json.loads(self.path.read_text(encoding="utf-8"))
        self._invites = list(data.get("invites", []))
        self._groups = list(data.get("groups", []))

    def _save(self) -> None:
        self.path.parent.mkdir(parents=True, exist_ok=True)
        payload = json.dumps({"version": 2, "invites": self._invites, "groups": self._groups}, indent=2)
        tmp = self.path.with_suffix(".tmp")
        tmp.write_text(payload + "\n", encoding="utf-8")
        os.chmod(tmp, 0o600)
        os.replace(tmp, self.path)
        os.chmod(self.path, 0o600)

    def create(self, label: str, max_uses: int, expires_at: float | None) -> dict[str, Any]:
        code = new_code()
        record = {
            "hash": code_hash(code),
            "prefix": code.split("-", 1)[0],
            "label": label,
            "maxUses": max_uses,
            "uses": 0,
            "createdAt": time.time(),
            "expiresAt": expires_at,
        }
        with self._lock:
            self._invites.append(record)
            self._save()
        return {"code": code, "record": record}

    def list_public(self) -> list[dict[str, Any]]:
        with self._lock:
            rows = []
            for item in self._invites:
                rows.append(
                    {
                        "prefix": item["prefix"],
                        "label": item["label"],
                        "maxUses": item["maxUses"],
                        "uses": item["uses"],
                        "createdAt": item["createdAt"],
                        "expiresAt": item["expiresAt"],
                        "expired": _expired(item),
                    }
                )
            return rows

    def status(self, code: str) -> str:
        """ok, used, expired or invalid. Never changes anything."""
        normalized = code.strip().upper()
        if not CODE_RE.match(normalized):
            return "invalid"
        digest = code_hash(normalized)
        with self._lock:
            match = next((item for item in self._invites if hmac.compare_digest(item["hash"], digest)), None)
        if match is None:
            return "invalid"
        if _expired(match):
            return "expired"
        if match["uses"] >= match["maxUses"]:
            return "used"
        return "ok"

    def revoke(self, code_or_prefix: str) -> dict[str, Any]:
        needle = code_or_prefix.strip().upper()
        with self._lock:
            if CODE_RE.match(needle):
                digest = code_hash(needle)
                matches = [item for item in self._invites if item["hash"] == digest]
            else:
                prefix = needle.split("-", 1)[0]
                matches = [item for item in self._invites if item["prefix"] == prefix]
            if not matches:
                raise ApiError(404, "invite_not_found", "No invite matches that code.")
            if len(matches) > 1:
                raise ApiError(
                    409,
                    "invite_ambiguous",
                    "Several invites start with that. Paste the full code.",
                )
            self._invites = [item for item in self._invites if item is not matches[0]]
            self._save()
            return {"label": matches[0]["label"], "prefix": matches[0]["prefix"]}

    def ensure_group(self, code: str, label: str = "friends", max_devices: int = 25) -> None:
        if not GROUP_RE.match(code):
            return
        digest = code_hash(code)
        with self._lock:
            if any(hmac.compare_digest(item["hash"], digest) for item in self._groups):
                return
            self._groups.append(
                {
                    "hash": digest,
                    "prefix": code.split("-", 1)[0],
                    "label": label,
                    "maxDevices": max_devices,
                    "revoked": False,
                    "createdAt": time.time(),
                    "devices": [],
                }
            )
            self._save()

    def create_group(self, label: str, max_devices: int) -> dict[str, Any]:
        code = new_group_code()
        self.ensure_group(code, label, max_devices)
        return {"code": code, "label": label, "maxDevices": max_devices}

    def list_groups(self) -> list[dict[str, Any]]:
        with self._lock:
            return [
                {
                    "prefix": item["prefix"],
                    "label": item["label"],
                    "maxDevices": item["maxDevices"],
                    "devices": len(item.get("devices", [])),
                    "revoked": bool(item.get("revoked")),
                }
                for item in self._groups
            ]

    def claim_group(self, code: str, device_name: str, public_key: str) -> dict[str, Any]:
        normalized = code.strip().upper()
        if not GROUP_RE.match(normalized):
            raise ApiError(400, "group_invalid", "That group code isn't valid.")
        if not valid_public_key(public_key.strip()):
            raise ApiError(400, "bad_key", "The device key isn't a usable public key.")
        digest = code_hash(normalized)
        with self._lock:
            group = next((item for item in self._groups if hmac.compare_digest(item["hash"], digest)), None)
            if group is None or group.get("revoked"):
                raise ApiError(403, "group_revoked", "This build's access code is no longer accepted.")
            if any(item.get("publicKey") == public_key and item.get("blocked") for item in group.get("devices", [])):
                raise ApiError(403, "device_blocked", "This device is blocked.")
            devices = group.setdefault("devices", [])
            existing = next((item for item in devices if item.get("publicKey") == public_key), None)
            if existing:
                return {"group": group, "device": existing, "fresh": False}
            if len(devices) >= int(group["maxDevices"]):
                raise ApiError(409, "group_full", "This access code has reached its device limit.")
            device = {
                "name": device_name,
                "publicKey": public_key,
                "clientId": "",
                "createdAt": time.time(),
            }
            devices.append(device)
            self._save()
            return {"group": group, "device": device, "fresh": True}

    def finish_claim(self, public_key: str, client_id: str) -> None:
        with self._lock:
            for group in self._groups:
                for device in group.get("devices", []):
                    if device.get("publicKey") == public_key:
                        device["clientId"] = client_id
            self._save()

    def drop_claim(self, public_key: str) -> None:
        with self._lock:
            for group in self._groups:
                group["devices"] = [
                item
                for item in group.get("devices", [])
                if not (item.get("publicKey") == public_key and not item.get("clientId"))
            ]
            self._save()

    def revoke_group(self, code_or_prefix: str) -> dict[str, Any]:
        needle = code_or_prefix.strip().upper()
        with self._lock:
            if GROUP_RE.match(needle):
                digest = code_hash(needle)
                matches = [item for item in self._groups if hmac.compare_digest(item["hash"], digest)]
            else:
                prefix = needle.split("-", 1)[0]
                matches = [item for item in self._groups if item["prefix"] == prefix and not item.get("revoked")]
            if not matches:
                raise ApiError(404, "group_not_found", "No group code matches that.")
            if len(matches) > 1:
                raise ApiError(409, "group_ambiguous", "Several group codes start with that. Paste the full code.")
            matches[0]["revoked"] = True
            client_ids = [item.get("clientId") for item in matches[0].get("devices", []) if item.get("clientId")]
            self._save()
            return {"label": matches[0]["label"], "prefix": matches[0]["prefix"], "clientIds": client_ids}

    def list_devices(self) -> list[dict[str, Any]]:
        with self._lock:
            rows = []
            for group in self._groups:
                for device in group.get("devices", []):
                    rows.append(dict(device))
            return rows

    def forget_client(self, client_id: str, block: bool) -> None:
        with self._lock:
            for group in self._groups:
                kept = []
                for device in group.get("devices", []):
                    if str(device.get("clientId") or "") != str(client_id):
                        kept.append(device)
                        continue
                    if block:
                        device["blocked"] = True
                        device["clientId"] = ""
                        kept.append(device)
                group["devices"] = kept
            self._save()

    def redeem(self, code: str) -> tuple[dict[str, Any], Callable[[], None], Callable[[], None]]:
        """Validate a code without consuming it.

        Returns the record plus commit() and rollback hooks. commit() increments
        the use count and must run only after a config was actually issued.
        """
        normalized = code.strip().upper()
        if not CODE_RE.match(normalized):
            raise ApiError(400, "invite_invalid", "That invite code isn't valid.")
        digest = code_hash(normalized)
        with self._lock:
            match = next((item for item in self._invites if hmac.compare_digest(item["hash"], digest)), None)
            if match is None:
                raise ApiError(400, "invite_invalid", "That invite code isn't valid.")
            if _expired(match):
                raise ApiError(410, "invite_expired", "That invite has expired. Ask for a new one.")
            if match["uses"] >= match["maxUses"]:
                raise ApiError(410, "invite_used", "That invite has already been used.")
            record = dict(match)

            def commit() -> None:
                with self._lock:
                    current = next((item for item in self._invites if item["hash"] == digest), None)
                    if current is None:
                        return
                    if current["uses"] >= current["maxUses"] or _expired(current):
                        raise ApiError(410, "invite_used", "That invite has already been used.")
                    current["uses"] += 1
                    self._save()

            def rollback() -> None:
                return None

            return record, commit, rollback


def _expired(item: dict[str, Any]) -> bool:
    expires = item.get("expiresAt")
    return bool(expires) and time.time() > float(expires)


# ---------------------------------------------------------------- device identity
#
# Apps prove which enrolled device they are without any new secret: both sides
# can compute the same X25519 shared secret, the device from its WireGuard
# private key and the server's public key, and this API from the server's
# WireGuard private key (in wg-easy's database) and the device's public key.
# Requests carry an HMAC over method, path and time made with that secret.

_P = 2**255 - 19
_A24 = 121665


def x25519(k: bytes, u: bytes) -> bytes:
    """RFC 7748 X25519, constant structure, pure Python (no extra packages)."""
    kk = bytearray(k)
    kk[0] &= 248
    kk[31] &= 127
    kk[31] |= 64
    scalar = int.from_bytes(kk, "little")
    x1 = int.from_bytes(u, "little") & ((1 << 255) - 1)
    x2, z2, x3, z3, swap = 1, 0, x1, 1, 0
    for t in reversed(range(255)):
        bit = (scalar >> t) & 1
        swap ^= bit
        if swap:
            x2, x3 = x3, x2
            z2, z3 = z3, z2
        swap = bit
        a = (x2 + z2) % _P
        aa = a * a % _P
        b = (x2 - z2) % _P
        bb = b * b % _P
        e = (aa - bb) % _P
        c = (x3 + z3) % _P
        d = (x3 - z3) % _P
        da = d * a % _P
        cb = c * b % _P
        x3 = (da + cb) ** 2 % _P
        z3 = x1 * (da - cb) ** 2 % _P
        x2 = aa * bb % _P
        z2 = e * (aa + _A24 * e) % _P
    if swap:
        x2, x3 = x3, x2
        z2, z3 = z3, z2
    return (x2 * pow(z2, _P - 2, _P) % _P).to_bytes(32, "little")


def device_signature(shared: bytes, method: str, path: str, stamp: str) -> str:
    return hmac.new(shared, f"{method.upper()}\n{path}\n{stamp}".encode("utf-8"), hashlib.sha256).hexdigest()


def is_private_ip(ip: str) -> bool:
    import ipaddress

    try:
        return ipaddress.ip_address(ip).is_private
    except ValueError:
        return False


def _recent(seen: Any, window: float = 180.0) -> bool:
    if not seen:
        return False
    try:
        stamp = datetime.fromisoformat(str(seen).replace("Z", "+00:00")).timestamp()
    except ValueError:
        return False
    return time.time() - stamp < window


FILTER_KEYS = ("adblock", "family", "safeSearch", "malware")


class ProfileStore:
    """Per-device extras: display name, avatar, admin flag, monthly data cap."""

    def __init__(self, path: Path) -> None:
        self.path = path
        self._lock = threading.RLock()
        self.data: dict[str, Any] = {"devices": {}, "autoPromoted": []}
        if path.exists():
            try:
                loaded = json.loads(path.read_text("utf-8"))
                if isinstance(loaded, dict):
                    self.data.update(loaded)
            except (OSError, json.JSONDecodeError):
                pass

    def save(self) -> None:
        with self._lock:
            self.path.parent.mkdir(parents=True, exist_ok=True)
            tmp = self.path.with_suffix(".tmp")
            tmp.write_text(json.dumps(self.data, indent=2), "utf-8")
            os.chmod(tmp, 0o600)
            tmp.replace(self.path)

    def get(self, client_id: str) -> dict[str, Any]:
        with self._lock:
            return dict(self.data["devices"].get(str(client_id), {}))

    def update(self, client_id: str, **fields: Any) -> dict[str, Any]:
        with self._lock:
            row = self.data["devices"].setdefault(str(client_id), {})
            row.update({k: v for k, v in fields.items() if v is not None})
            self.save()
            return dict(row)

    def forget(self, client_id: str) -> None:
        with self._lock:
            self.data["devices"].pop(str(client_id), None)
            self.save()


class WgEasyClient:
    def __init__(self, settings: Settings, opener: Callable[..., Any] | None = None) -> None:
        self.settings = settings
        token = base64.b64encode(
            f"{settings.wg_easy_username}:{settings.wg_easy_password}".encode("utf-8")
        ).decode("ascii")
        self._auth = f"Basic {token}"
        self._open = opener or urllib.request.urlopen

    def create(self, name: str) -> str:
        # wg-easy 15 rejects a new client without expiresAt; null means it never expires.
        payload = self._request("POST", "/api/client", {"name": name, "expiresAt": None})
        if isinstance(payload, dict):
            for key in ("clientId", "client_id", "id"):
                if payload.get(key) is not None:
                    return str(payload[key])
        raise WgEasyError("wg-easy did not return a client id.")

    def configuration(self, client_id: str) -> str:
        raw = self._request("GET", f"/api/client/{client_id}/configuration", None, text=True)
        if "[Interface]" not in raw or "[Peer]" not in raw:
            raise WgEasyError("wg-easy returned something that is not a WireGuard config.")
        return raw

    def list_clients(self) -> list[dict[str, Any]]:
        payload = self._request("GET", "/api/client", None)
        if isinstance(payload, list):
            return [item for item in payload if isinstance(item, dict)]
        if isinstance(payload, dict):
            for key in ("clients", "data", "items"):
                value = payload.get(key)
                if isinstance(value, list):
                    return [item for item in value if isinstance(item, dict)]
        return []

    def delete(self, client_id: str) -> None:
        try:
            self._request("DELETE", f"/api/client/{client_id}", None)
        except WgEasyError:
            return

    def set_enabled(self, client_id: str, enabled: bool) -> None:
        self._request("POST", f"/api/client/{client_id}/{'enable' if enabled else 'disable'}", {})

    def enroll(self, name: str, public_key: str) -> dict[str, Any]:
        """Create a peer, then swap in the device's public key.

        wg-easy generates its own key. The private key never leaves this
        function. The device key replaces it in wg-easy's database, and a
        disable/enable cycle rewrites the live interface from that database.
        """
        client_id = self.create(name)
        try:
            install_device_public_key(self.settings.wg_db_path, client_id, public_key)
            self._request("POST", f"/api/client/{client_id}/disable", {})
            self._request("POST", f"/api/client/{client_id}/enable", {})
            config = self.configuration(client_id)
        except Exception:
            self.delete(client_id)
            raise
        session = session_from_config(config)
        session["clientId"] = client_id
        if "PrivateKey" in config:
            # The downloaded file still contains wg-easy's private key. Callers
            # must use session_from_config, which drops it.
            pass
        return session

    def _request(
        self,
        method: str,
        path: str,
        body: dict[str, Any] | None,
        text: bool = False,
    ) -> Any:
        data = None if body is None else json.dumps(body).encode("utf-8")
        req = urllib.request.Request(
            f"{self.settings.wg_easy_url}{path}",
            data=data,
            method=method,
            headers={
                "Authorization": self._auth,
                "Accept": "text/plain, application/json",
                **({"Content-Type": "application/json"} if data else {}),
            },
        )
        try:
            with self._open(req, timeout=20) as response:
                raw = response.read()
        except urllib.error.HTTPError as exc:
            detail = exc.read(512).decode("utf-8", "replace")
            raise WgEasyError(f"wg-easy answered {exc.code}: {detail[:180]}") from exc
        except (urllib.error.URLError, TimeoutError, OSError) as exc:
            raise WgEasyError(f"Could not reach wg-easy ({exc}).") from exc
        decoded = raw.decode("utf-8", "replace")
        if text:
            return decoded
        if not decoded.strip():
            return {}
        try:
            return json.loads(decoded)
        except json.JSONDecodeError:
            return {"raw": decoded}


class RateLimiter:
    def __init__(self, limit: int = 8, window: float = 600.0) -> None:
        self.limit = limit
        self.window = window
        self._hits: dict[str, list[float]] = {}
        self._lock = threading.Lock()

    def check(self, key: str) -> None:
        now = time.time()
        with self._lock:
            recent = [stamp for stamp in self._hits.get(key, []) if now - stamp < self.window]
            if len(recent) >= self.limit:
                self._hits[key] = recent
                raise ApiError(429, "slow_down", "Too many attempts. Wait a few minutes and try again.")
            recent.append(now)
            self._hits[key] = recent


# ---------------------------------------------------------------- one-tap invite page

PAGE_LIMITER = RateLimiter(limit=90, window=600.0)
_release_cache: dict[str, Any] = {"at": 0.0, "value": None}
_release_lock = threading.Lock()


def latest_downloads(repo: str, opener: Callable[..., Any] | None = None) -> dict[str, str]:
    """Direct links to the newest APK and Windows installer, cached for 15 minutes.

    Falls back to the releases page when GitHub can't be reached.
    """
    page = f"https://github.com/{repo}/releases/latest"
    now = time.time()
    with _release_lock:
        cached = _release_cache.get("value")
        if cached and now - float(_release_cache["at"]) < 900:
            return cached
    result = {"page": page, "apk": page, "exe": page, "version": ""}
    try:
        request = urllib.request.Request(
            f"https://api.github.com/repos/{repo}/releases/latest",
            headers={"Accept": "application/vnd.github+json", "User-Agent": "ghostvpn-invite"},
        )
        with (opener or urllib.request.urlopen)(request, timeout=4) as response:
            data = json.loads(response.read().decode("utf-8"))
        result["version"] = str(data.get("tag_name") or "").lstrip("v")
        for asset in data.get("assets", []):
            name = str(asset.get("name") or "")
            url = str(asset.get("browser_download_url") or "")
            if not url.startswith(f"https://github.com/{repo}/"):
                continue
            if name.lower().endswith(".apk"):
                result["apk"] = url
            elif name.lower().endswith(".exe"):
                result["exe"] = url
    except Exception:
        with _release_lock:
            if cached:
                return cached
        return result
    with _release_lock:
        _release_cache["at"] = now
        _release_cache["value"] = result
    return result


def _esc(value: str) -> str:
    return (
        value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace('"', "&quot;").replace("'", "&#39;")
    )


PAGE_CSS = """
*{box-sizing:border-box;margin:0}
html,body{min-height:100%}
body{font-family:system-ui,-apple-system,"Segoe UI",Roboto,sans-serif;color:#eef0ff;background:#07080d;
background-image:radial-gradient(900px 600px at 15% -10%,rgba(124,92,255,.35),transparent 60%),
radial-gradient(800px 600px at 110% 10%,rgba(0,214,170,.22),transparent 60%),
radial-gradient(700px 500px at 50% 120%,rgba(255,92,170,.18),transparent 60%);
display:flex;justify-content:center;padding:28px 16px;-webkit-font-smoothing:antialiased}
main{width:100%;max-width:440px}
.glass{background:linear-gradient(160deg,rgba(255,255,255,.10),rgba(255,255,255,.04));border:1px solid rgba(255,255,255,.14);
border-radius:24px;backdrop-filter:blur(22px) saturate(140%);-webkit-backdrop-filter:blur(22px) saturate(140%);
box-shadow:0 18px 50px rgba(0,0,0,.45),inset 0 1px 0 rgba(255,255,255,.12)}
.hero{padding:30px 24px 24px;text-align:center}
.ghost{width:84px;height:84px;margin:0 auto 14px;filter:drop-shadow(0 8px 24px rgba(124,92,255,.6))}
h1{font-size:26px;font-weight:700;letter-spacing:-.4px}
.sub{margin-top:8px;color:#aab0d0;font-size:15px;line-height:1.45}
.step{margin-top:14px;padding:18px 18px 16px}
.step h2{font-size:12px;letter-spacing:1.4px;text-transform:uppercase;color:#8d94bd;font-weight:600;margin-bottom:12px}
.btn{display:flex;align-items:center;justify-content:center;gap:8px;width:100%;padding:15px 18px;border-radius:16px;border:1px solid rgba(255,255,255,.16);
background:rgba(255,255,255,.07);color:#eef0ff;font-size:16px;font-weight:600;text-decoration:none;cursor:pointer;font-family:inherit}
.btn+.btn{margin-top:10px}
.btn.primary{background:linear-gradient(135deg,#7c5cff,#00d6aa);border-color:transparent;color:#06070c;box-shadow:0 10px 30px rgba(124,92,255,.45)}
.btn.hl{border-color:rgba(0,214,170,.7);box-shadow:0 0 0 3px rgba(0,214,170,.15)}
.note{margin-top:10px;font-size:13px;color:#8d94bd;line-height:1.45}
.state{padding:22px;text-align:center;margin-top:14px}
.state b{display:block;font-size:18px;margin-bottom:6px}
.ok{color:#00d6aa}
.copied{color:#00d6aa;font-size:13px;margin-top:8px;min-height:18px;text-align:center}
footer{margin-top:18px;text-align:center;color:#6c7399;font-size:12px}
"""

GHOST_SVG = (
    '<svg class="ghost" viewBox="0 0 96 96" aria-hidden="true"><defs><linearGradient id="g" x1="0" y1="0" x2="1" y2="1">'
    '<stop offset="0" stop-color="#9d86ff"/><stop offset="1" stop-color="#00d6aa"/></linearGradient></defs>'
    '<path d="M48 8C28 8 16 23 16 42v38c0 4 4 6 7 3l7-7 8 8c2 2 5 2 7 0l3-4 3 4c2 2 5 2 7 0l8-8 7 7c3 3 7 1 7-3V42C80 23 68 8 48 8z" fill="url(#g)"/>'
    '<circle cx="37" cy="42" r="6" fill="#07080d"/><circle cx="59" cy="42" r="6" fill="#07080d"/>'
    '<path d="M40 58c4 5 12 5 16 0" stroke="#07080d" stroke-width="4" stroke-linecap="round" fill="none"/></svg>'
)


def render_invite_page(settings: Settings, code: str, state: str, downloads: dict[str, str], user_agent: str = "") -> str:
    name = _esc(settings.server_name)
    ua = user_agent.lower()
    android = "android" in ua
    windows = "windows" in ua
    deep = (
        f"ghostvpn://import?host={settings.public_host}&port={settings.public_api_port}"
        f"&code={code}&pin={settings.cert_sha256}"
    )
    head = (
        '<!doctype html><html lang="en"><head><meta charset="utf-8">'
        '<meta name="viewport" content="width=device-width,initial-scale=1">'
        '<meta name="robots" content="noindex,nofollow"><meta name="theme-color" content="#07080d">'
        f"<title>Join {name} on GhostVPN</title><style>{PAGE_CSS}</style></head><body><main>"
    )
    hero = (
        f'<div class="glass hero">{GHOST_SVG}<h1>Join {name}</h1>'
        '<p class="sub">A private VPN for friends. Install the app, open it, and you are connected. Nothing to type.</p></div>'
    )
    if state != "ok":
        reasons = {
            "used": ("This invite was already used", "Each invite works once. Ask for a fresh one."),
            "expired": ("This invite has expired", "Invites last a few days. Ask for a fresh one."),
        }
        title, text = reasons.get(state, ("This invite isn't valid", "Check the link, or ask for a new one."))
        body = f'<div class="glass state"><b>{_esc(title)}</b><span class="sub">{_esc(text)}</span></div>'
        return head + hero + body + "<footer>GhostVPN</footer></main></body></html>"

    if android:
        host_path = deep[len("ghostvpn://"):]
        fallback = quote(downloads["apk"], safe="")
        open_href = f"intent://{host_path}#Intent;scheme=ghostvpn;package=family.ghost.vpn;S.browser_fallback_url={fallback};end"
    else:
        open_href = deep
    apk_cls = "btn hl" if android else "btn"
    exe_cls = "btn hl" if windows else "btn"
    version = _esc(downloads.get("version", ""))
    vtext = f" (v{version})" if version else ""
    steps = (
        '<div class="glass step"><h2>1 &middot; Get the app</h2>'
        f'<a class="{apk_cls}" id="apk" href="{_esc(downloads["apk"])}">Android app{vtext}</a>'
        f'<a class="{exe_cls}" id="exe" href="{_esc(downloads["exe"])}">Windows app{vtext}</a>'
        '<p class="note">Tapping a download copies your invite. When GhostVPN opens for the first time it finds the invite and joins by itself.</p>'
        "</div>"
        '<div class="glass step"><h2>2 &middot; Open your invite</h2>'
        f'<a class="btn primary" id="open" href="{_esc(open_href)}">Open in GhostVPN</a>'
        '<button class="btn" id="copy" type="button">Copy invite</button>'
        '<div class="copied" id="copied"></div>'
        '<p class="note">Already installed? Tap Open. This invite works once and then stops working.</p></div>'
    )
    script = (
        "<script>(function(){var invite=" + json.dumps(deep) + ";"
        "function copy(){var done=function(){var e=document.getElementById('copied');e.textContent='Invite copied. Open GhostVPN to join.';};"
        "try{if(navigator.clipboard&&navigator.clipboard.writeText){return navigator.clipboard.writeText(invite).then(done,function(){});}}catch(e){}"
        "try{var t=document.createElement('textarea');t.value=invite;t.style.position='fixed';t.style.opacity='0';document.body.appendChild(t);t.select();document.execCommand('copy');document.body.removeChild(t);done();}catch(e){}}"
        "['apk','exe','copy'].forEach(function(id){document.getElementById(id).addEventListener('click',copy);});"
        "})();</script>"
    )
    return head + hero + steps + "<footer>GhostVPN &middot; private, invite only</footer>" + script + "</main></body></html>"



class App:
    def __init__(self, settings: Settings, store: InviteStore, wg: Any, limiter: RateLimiter | None = None) -> None:
        self.settings = settings
        self.store = store
        self.wg = wg
        self.limiter = limiter or RateLimiter()
        self._stats_cache: tuple[float, dict[str, Any]] | None = None
        self.profiles = ProfileStore(settings.profiles_path)
        self._shared: dict[str, bytes] = {}
        self._server_key: bytes | None = None

    def handle(self, method: str, path: str, headers: dict[str, str], body: bytes, client_ip: str) -> tuple[int, dict[str, Any]]:
        try:
            parsed = urlparse(path)
            route = parsed.path.rstrip("/") or "/"
            payload = self._route(method.upper(), route, headers, body, client_ip)
            return 200, payload
        except ApiError as exc:
            return exc.status, {"error": exc.code, "message": exc.message}

    def _route(self, method: str, route: str, headers: dict[str, str], body: bytes, client_ip: str) -> dict[str, Any]:
        if method == "GET" and route == "/v1/health":
            return {"ok": True, "service": "ghostvpn-api", "version": VERSION}
        if method == "GET" and route == "/v1/status":
            return {
                "ok": True,
                "serverName": self.settings.server_name,
                "host": self.settings.public_host,
                "wireguardPort": self.settings.wg_port,
                "apiPort": self.settings.public_api_port,
            }
        if method == "GET" and route == "/v1/stats":
            return self._stats()
        if method == "GET" and route == "/v1/whoami":
            # Through the tunnel the request reaches us from inside the server
            # (a private address); without it, from the phone's real address.
            return {"ok": True, "ip": client_ip, "inTunnel": is_private_ip(client_ip)}
        if route == "/v1/me" and method == "GET":
            return self._me(self._device(headers, method, route))
        if route == "/v1/me" and method == "POST":
            client_id = self._device(headers, method, route)
            data = self._json(body)
            self.profiles.update(client_id, **self._profile_fields(data, admin_fields=False))
            return self._me(client_id)
        if route.startswith("/v1/admin/peers/") and route.endswith("/profile") and method == "POST":
            self._require_admin(headers, method, route)
            client_id = route.split("/")[-2]
            data = self._json(body)
            fields = self._profile_fields(data, admin_fields=True)
            self.profiles.update(client_id, **fields)
            if "capGb" in fields:
                self.enforce_caps(force=True)
            return {"ok": True, "peer": next((r for r in self._peer_rows() if r["clientId"] == client_id), None)}
        if route == "/v1/me/filters" and method == "GET":
            return self._filters(self._device(headers, method, route))
        if route == "/v1/me/filters" and method == "POST":
            client_id = self._device(headers, method, route)
            return self._set_filters(client_id, self._json(body))
        if route == "/v1/admin/online" and method == "GET":
            self._require_admin(headers, method, route)
            return {"online": [r for r in self._peer_rows() if r.get("online")]}
        if route.startswith("/v1/admin/peers/") and method == "POST" and route.split("/")[-1] in (
            "disconnect", "resume", "ban", "unban"
        ):
            viewer = self._require_admin(headers, method, route)
            parts = route.split("/")
            return self._peer_action(parts[-2], parts[-1], viewer)
        if route == "/v1/redeem" and method == "POST":
            self.limiter.check(client_ip)
            return self._redeem(self._json(body))
        if route == "/v1/enroll" and method == "POST":
            self.limiter.check(f"enroll:{client_ip}")
            return self._enroll(self._json(body))
        if route == "/v1/admin/groups" and method == "GET":
            self._require_admin(headers, method, route)
            return {"groups": self.store.list_groups()}
        if route == "/v1/admin/groups" and method == "POST":
            self._require_admin(headers, method, route)
            return self._create_group(self._json(body))
        if route.startswith("/v1/admin/groups/") and method == "DELETE":
            self._require_admin(headers, method, route)
            revoked = self.store.revoke_group(route.rsplit("/", 1)[-1])
            for client_id in revoked.get("clientIds", []):
                self.wg.delete(str(client_id))
            return {"revoked": revoked}
        if route == "/v1/admin/peers" and method == "GET":
            viewer = self._require_admin(headers, method, route)
            return {"peers": self._peer_rows(viewer)}
        if route.startswith("/v1/admin/peers/") and route.endswith("/kick") and method == "POST":
            self._require_admin(headers, method, route)
            client_id = route.split("/")[-2]
            return self._kick(client_id)
        if route.startswith("/v1/admin/peers/") and route.endswith("/block") and method == "POST":
            self._require_admin(headers, method, route)
            client_id = route.split("/")[-2]
            return self._block(client_id)
        if route == "/v1/speedtest" and method == "POST":
            self.limiter.check(f"speed:{headers.get('x-ghost-key') or client_ip}")
            return {"ok": True, "bytes": len(body)}
        if route == "/v1/admin/invites" and method == "GET":
            self._require_admin(headers, method, route)
            return {"invites": self.store.list_public()}
        if route == "/v1/admin/invites" and method == "POST":
            self._require_admin(headers, method, route)
            return self._create(self._json(body))
        if route.startswith("/v1/admin/invites/") and method == "DELETE":
            self._require_admin(headers, method, route)
            code = route.rsplit("/", 1)[-1]
            return {"revoked": self.store.revoke(code)}
        raise ApiError(404, "not_found", "No such GhostVPN API route.")

    def page(self, path: str, headers: dict[str, str], client_ip: str) -> tuple[int, str, dict[str, str], bytes] | None:
        """Public HTML and well-known files. Returns None when the path isn't one of them."""
        if path == "/.well-known/assetlinks.json":
            if not self.settings.app_cert_sha256:
                return 404, "application/json", {}, b"[]"
            links = [
                {
                    "relation": ["delegate_permission/common.handle_all_urls"],
                    "target": {
                        "namespace": "android_app",
                        "package_name": "family.ghost.vpn",
                        "sha256_cert_fingerprints": [self.settings.app_cert_sha256],
                    },
                }
            ]
            return 200, "application/json", {"Cache-Control": "public, max-age=3600"}, json.dumps(links).encode("utf-8")
        if path.startswith("/i/"):
            try:
                PAGE_LIMITER.check(f"page:{client_ip}")
            except ApiError:
                return 429, "text/plain; charset=utf-8", {}, b"Too many requests. Try again in a few minutes."
            code = path[3:].strip().upper()
            state = self.store.status(code)
            downloads = latest_downloads(self.settings.github_repo) if state == "ok" else {}
            lower = {k.lower(): v for k, v in headers.items()}
            html = render_invite_page(self.settings, code if state == "ok" else "", state, downloads, lower.get("user-agent", ""))
            extra = {
                "Cache-Control": "no-store",
                "Referrer-Policy": "no-referrer",
                "X-Robots-Tag": "noindex, nofollow",
                "X-Content-Type-Options": "nosniff",
                "Content-Security-Policy": "default-src 'none'; style-src 'unsafe-inline'; script-src 'unsafe-inline'; img-src data:; base-uri 'none'; form-action 'none'",
            }
            return 200, "text/html; charset=utf-8", extra, html.encode("utf-8")
        return None

    def _require_admin(self, headers: dict[str, str], method: str = "", route: str = "") -> str:
        """Admin token, or a signed request from a device flagged admin. Returns the device id or ""."""
        got = headers.get("authorization") or headers.get("Authorization") or ""
        if got and hmac.compare_digest(got, f"Bearer {self.settings.admin_token}"):
            return ""
        if headers.get("x-ghost-key") or headers.get("X-Ghost-Key"):
            client_id = self._device(headers, method, route)
            if self.profiles.get(client_id).get("admin"):
                return client_id
            raise ApiError(403, "not_admin", "This device isn't an admin. Ask the owner to promote it.")
        raise ApiError(401, "unauthorized", "Admin token missing or wrong.")

    def _server_private_key(self) -> bytes:
        if self._server_key is None:
            connection = sqlite3.connect(f"file:{self.settings.wg_db_path}?mode=ro", uri=True, timeout=5)
            try:
                row = connection.execute("SELECT private_key FROM interfaces_table LIMIT 1").fetchone()
            finally:
                connection.close()
            if not row or not row[0]:
                raise ApiError(503, "no_server_key", "The server key isn't available yet.")
            self._server_key = base64.b64decode(row[0])
        return self._server_key

    def _client_for_key(self, public_key: str) -> str:
        connection = sqlite3.connect(f"file:{self.settings.wg_db_path}?mode=ro", uri=True, timeout=5)
        try:
            row = connection.execute("SELECT id, enabled FROM clients_table WHERE public_key = ?", (public_key,)).fetchone()
        finally:
            connection.close()
        if not row:
            raise ApiError(401, "unknown_device", "This device isn't enrolled on this server.")
        return str(row[0])

    def _device(self, headers: dict[str, str], method: str, route: str) -> str:
        """Checks a request signed with the device's WireGuard key. Returns its client id."""
        lower = {k.lower(): v for k, v in headers.items()}
        key = lower.get("x-ghost-key", "").strip()
        stamp = lower.get("x-ghost-time", "").strip()
        sig = lower.get("x-ghost-sig", "").strip().lower()
        if not (valid_public_key(key) and stamp.isdigit() and sig):
            raise ApiError(401, "unsigned", "This request needs the device signature.")
        if abs(time.time() - int(stamp)) > 300:
            raise ApiError(401, "clock", "This device's clock is off by more than 5 minutes.")
        client_id = self._client_for_key(key)
        shared = self._shared.get(key)
        if shared is None:
            shared = x25519(self._server_private_key(), base64.b64decode(key))
            self._shared[key] = shared
        if not hmac.compare_digest(device_signature(shared, method, route, stamp), sig):
            raise ApiError(401, "bad_signature", "The device signature didn't match.")
        return client_id

    def _profile_fields(self, data: dict[str, Any], admin_fields: bool) -> dict[str, Any]:
        out: dict[str, Any] = {}
        if "displayName" in data:
            name = re.sub(r"[\x00-\x1f<>]", "", str(data.get("displayName") or "")).strip()[:32]
            out["displayName"] = name
        if "avatar" in data:
            avatar = str(data.get("avatar") or "ghost")
            if avatar not in AVATARS:
                raise ApiError(400, "bad_avatar", "Unknown avatar.")
            out["avatar"] = avatar
        if admin_fields and "capGb" in data:
            try:
                cap = float(data.get("capGb") or 0)
            except (TypeError, ValueError) as exc:
                raise ApiError(400, "bad_request", "capGb must be a number.") from exc
            if not 0 <= cap <= 10000:
                raise ApiError(400, "bad_request", "capGb must be between 0 and 10000.")
            out["capGb"] = cap
        if admin_fields and "admin" in data:
            out["admin"] = bool(data.get("admin"))
        return out

    def _me(self, client_id: str) -> dict[str, Any]:
        profile = self.profiles.get(client_id)
        row = next((r for r in self._peer_rows(client_id) if r["clientId"] == client_id), {})
        return {
            "ok": True,
            "clientId": client_id,
            "name": row.get("name") or "device",
            "displayName": profile.get("displayName") or "",
            "avatar": profile.get("avatar") or "ghost",
            "admin": bool(profile.get("admin")),
            "capGb": profile.get("capGb") or 0,
            "monthBytes": row.get("monthBytes") or 0,
            "capped": bool(profile.get("capped")),
            "paused": bool(profile.get("paused")),
            "banned": bool(profile.get("banned")),
        }

    def _month_usage(self, client_id: str, total: int) -> int:
        """Bytes this calendar month, from wg-easy's running counters and a stored baseline."""
        month = time.strftime("%Y-%m")
        profile = self.profiles.get(client_id)
        if profile.get("month") != month or total < int(profile.get("base", 0)):
            changes: dict[str, Any] = {"month": month, "base": 0 if profile.get("month") == month else total}
            if profile.get("month") != month and profile.get("capped"):
                changes["capped"] = False
            self.profiles.update(client_id, **changes)
            profile = self.profiles.get(client_id)
        return max(0, total - int(profile.get("base", 0)))

    def enforce_caps(self, force: bool = False) -> None:
        try:
            listing = self.wg.list_clients()
        except Exception:
            return
        for item in listing:
            client_id = str(item.get("id"))
            total = int(item.get("transferRx") or 0) + int(item.get("transferTx") or 0)
            used = self._month_usage(client_id, total)
            profile = self.profiles.get(client_id)
            cap = float(profile.get("capGb") or 0)
            over = cap > 0 and used >= cap * 1_000_000_000
            if over and not profile.get("capped"):
                try:
                    self.wg.set_enabled(client_id, False)
                    self.profiles.update(client_id, capped=True)
                except Exception:
                    pass
            elif profile.get("capped") and not over and not (profile.get("paused") or profile.get("banned")):
                try:
                    self.wg.set_enabled(client_id, True)
                    self.profiles.update(client_id, capped=False)
                except Exception:
                    pass

    def _peer_action(self, client_id: str, action: str, viewer: str) -> dict[str, Any]:
        """Reversible admin controls. The peer and its config stay; only its tunnel is switched."""
        if not client_id.isdigit():
            raise ApiError(400, "bad_request", "Unknown device.")
        if viewer and viewer == client_id and action in ("disconnect", "ban"):
            raise ApiError(400, "self", "You can't disconnect or ban the device you're using.")
        if action == "disconnect":
            self.wg.set_enabled(client_id, False)
            self.profiles.update(client_id, paused=True)
        elif action == "ban":
            self.wg.set_enabled(client_id, False)
            self.profiles.update(client_id, banned=True, paused=False)
        else:  # resume / unban
            changes: dict[str, Any] = {"paused": False}
            if action == "unban":
                changes["banned"] = False
            self.profiles.update(client_id, **changes)
            profile = self.profiles.get(client_id)
            if not profile.get("banned") and not profile.get("capped"):
                self.wg.set_enabled(client_id, True)
        return {"ok": True, "peer": next((r for r in self._peer_rows(viewer) if r["clientId"] == client_id), None)}

    def _adguard(self, path: str, payload: dict[str, Any] | None = None) -> Any:
        if not self.settings.adguard_url:
            raise ApiError(503, "no_dns", "Family filters aren't available on this server.")
        token = base64.b64encode(
            f"{self.settings.adguard_username}:{self.settings.adguard_password}".encode("utf-8")
        ).decode("ascii")
        data = None if payload is None else json.dumps(payload).encode("utf-8")
        req = urllib.request.Request(
            f"{self.settings.adguard_url}{path}",
            data=data,
            method="GET" if data is None else "POST",
            headers={"Authorization": f"Basic {token}", "Content-Type": "application/json"},
        )
        try:
            with urllib.request.urlopen(req, timeout=6) as response:
                raw = response.read().decode("utf-8")
        except urllib.error.URLError as exc:
            raise ApiError(502, "dns_unavailable", "The server's DNS filter didn't answer.") from exc
        return json.loads(raw) if raw.strip().startswith(("{", "[")) else raw

    def _client_address(self, client_id: str) -> str:
        for item in self.wg.list_clients():
            if str(item.get("id")) == str(client_id):
                return str(item.get("ipv4Address") or "")
        raise ApiError(404, "unknown_device", "This device isn't on the server any more.")

    def _filters(self, client_id: str) -> dict[str, Any]:
        stored = self.profiles.get(client_id).get("filters") or {}
        out = {"adblock": True, "family": False, "safeSearch": False, "malware": True}
        out.update({k: bool(stored[k]) for k in FILTER_KEYS if k in stored})
        return {"ok": True, "filters": out, "dns": "10.8.0.1"}

    def _set_filters(self, client_id: str, data: dict[str, Any]) -> dict[str, Any]:
        current = self._filters(client_id)["filters"]
        for key in FILTER_KEYS:
            if key in data:
                current[key] = bool(data[key])
        address = self._client_address(client_id)
        name = f"ghostvpn-{client_id}"
        settings = {
            "name": name,
            "ids": [address],
            "use_global_settings": False,
            "filtering_enabled": current["adblock"],
            "parental_enabled": current["family"],
            "safebrowsing_enabled": current["malware"],
            "safe_search": {
                "enabled": current["safeSearch"] or current["family"],
                "bing": True, "duckduckgo": True, "ecosia": True, "google": True,
                "pixabay": True, "yandex": True, "youtube": True,
            },
            "use_global_blocked_services": True,
            "tags": [],
            "upstreams": [],
        }
        existing = self._adguard("/control/clients") or {}
        names = {c.get("name") for c in (existing.get("clients") or [])}
        if name in names:
            self._adguard("/control/clients/update", {"name": name, "data": settings})
        else:
            self._adguard("/control/clients/add", settings)
        self.profiles.update(client_id, filters=current)
        return {"ok": True, "filters": current, "dns": "10.8.0.1"}

    def maybe_auto_admin(self, client_id: str, device_name: str) -> None:
        names = [n.strip().lower() for n in self.settings.auto_admin_names.split(",") if n.strip()]
        done = self.profiles.data.setdefault("autoPromoted", [])
        lowered = device_name.lower()
        if lowered in names and lowered not in done:
            done.append(lowered)
            self.profiles.update(client_id, admin=True)

    def _json(self, body: bytes) -> dict[str, Any]:
        if len(body) > MAX_BODY:
            raise ApiError(413, "too_large", "That request is too large.")
        if not body:
            return {}
        try:
            data = json.loads(body.decode("utf-8"))
        except (UnicodeDecodeError, json.JSONDecodeError) as exc:
            raise ApiError(400, "bad_json", "The request body was not JSON.") from exc
        if not isinstance(data, dict):
            raise ApiError(400, "bad_json", "The request body must be a JSON object.")
        return data

    def _create(self, data: dict[str, Any]) -> dict[str, Any]:
        label = safe_name(str(data.get("label") or "friend"), "friend")
        try:
            max_uses = int(data.get("maxUses", 2))
            days = int(data.get("expiresInDays", 30))
        except (TypeError, ValueError) as exc:
            raise ApiError(400, "bad_request", "maxUses and expiresInDays must be numbers.") from exc
        if not 1 <= max_uses <= 20:
            raise ApiError(400, "bad_request", "maxUses must be between 1 and 20.")
        if not 0 <= days <= 365:
            raise ApiError(400, "bad_request", "expiresInDays must be between 0 and 365.")
        expires_at = None if days == 0 else time.time() + days * 86400
        created = self.store.create(label, max_uses, expires_at)
        code = created["code"]
        link = invite_link(self.settings, code)
        web = invite_web_url(self.settings, code)
        return {
            "code": code,
            "prefix": code.split("-", 1)[0],
            "label": label,
            "maxUses": max_uses,
            "expiresAt": expires_at,
            "createdAt": created["record"]["createdAt"],
            "invite": link,
            "url": web,
            "message": friend_message(self.settings.server_name, link, web),
        }

    def _redeem(self, data: dict[str, Any]) -> dict[str, Any]:
        code = str(data.get("code") or "")
        device = safe_name(str(data.get("deviceName") or "device"), "device")
        record, commit, _rollback = self.store.redeem(code)
        client_name = safe_name(f"{record['label']}-{device}", "friend")
        client_id = ""
        try:
            client_id = self.wg.create(client_name)
            config = self.wg.configuration(client_id)
            commit()
        except ApiError:
            if client_id:
                self.wg.delete(client_id)
            raise
        return {
            "config": config,
            "clientId": client_id,
            "serverName": self.settings.server_name,
            "endpoint": f"{self.settings.public_host}:{self.settings.wg_port}",
            "fingerprint": self.settings.cert_sha256,
        }

    def _create_group(self, data: dict[str, Any]) -> dict[str, Any]:
        label = safe_name(str(data.get("label") or "friends"), "friends")
        try:
            max_devices = int(data.get("maxDevices", 25))
        except (TypeError, ValueError) as exc:
            raise ApiError(400, "bad_request", "maxDevices must be a number.") from exc
        if not 1 <= max_devices <= 100:
            raise ApiError(400, "bad_request", "maxDevices must be between 1 and 100.")
        created = self.store.create_group(label, max_devices)
        created["message"] = (
            "Bake this group code into the apps, then rebuild them. "
            "Revoking it stops new devices. Devices already enrolled stay until you delete them here."
        )
        return created

    def _peer_rows(self, viewer: str = "") -> list[dict[str, Any]]:
        live: dict[str, dict[str, Any]] = {}
        try:
            listing = self.wg.list_clients()
        except Exception:
            listing = []
        for item in listing:
            if isinstance(item, dict) and item.get("id") is not None:
                live[str(item.get("id"))] = item
        rows = []
        for group in self.store.list_devices():
            client_id = str(group.get("clientId") or "")
            live_row = live.get(client_id) or {}
            profile = self.profiles.get(client_id)
            total = int(live_row.get("transferRx") or 0) + int(live_row.get("transferTx") or 0)
            rows.append(
                {
                    "clientId": client_id,
                    "name": group.get("name") or "device",
                    "displayName": profile.get("displayName") or "",
                    "avatar": profile.get("avatar") or "ghost",
                    "admin": bool(profile.get("admin")),
                    "capGb": profile.get("capGb") or 0,
                    "capped": bool(profile.get("capped")),
                    "monthBytes": self._month_usage(client_id, total) if client_id in live else 0,
                    "you": bool(viewer) and viewer == client_id,
                    "enabled": bool(live_row.get("enabled", True)),
                    "blocked": bool(group.get("blocked")),
                    "createdAt": group.get("createdAt"),
                    "transferRx": live_row.get("transferRx"),
                    "transferTx": live_row.get("transferTx"),
                    "lastHandshake": live_row.get("latestHandshakeAt"),
                    "online": _recent(live_row.get("latestHandshakeAt")),
                    "address": live_row.get("ipv4Address") or "",
                    "paused": bool(profile.get("paused")),
                    "banned": bool(profile.get("banned")),
                }
            )
        return rows

    def _stats(self) -> dict[str, Any]:
        """Counts only: devices online, and AdGuard's blocked and total queries.

        No names, keys or addresses, so any enrolled app can show it.
        """
        now = time.time()
        if self._stats_cache and now - self._stats_cache[0] < 20:
            return self._stats_cache[1]
        online = 0
        devices = 0
        rx = 0
        tx = 0
        try:
            listing = self.wg.list_clients()
        except Exception:
            listing = []
        for item in listing:
            devices += 1
            rx += int(item.get("transferRx") or 0)
            tx += int(item.get("transferTx") or 0)
            seen = item.get("latestHandshakeAt")
            if seen:
                try:
                    stamp = datetime.fromisoformat(str(seen).replace("Z", "+00:00")).timestamp()
                except ValueError:
                    stamp = 0
                if now - stamp < 180:
                    online += 1
        result: dict[str, Any] = {
            "ok": True,
            "serverName": self.settings.server_name,
            "online": online,
            "devices": devices,
            "transferBytes": rx + tx,
            "blocked": None,
            "queries": None,
        }
        if self.settings.adguard_url:
            try:
                token = base64.b64encode(
                    f"{self.settings.adguard_username}:{self.settings.adguard_password}".encode("utf-8")
                ).decode("ascii")
                req = urllib.request.Request(
                    f"{self.settings.adguard_url}/control/stats",
                    headers={"Authorization": f"Basic {token}"},
                )
                with urllib.request.urlopen(req, timeout=5) as response:
                    data = json.loads(response.read().decode("utf-8"))
                result["blocked"] = int(data.get("num_blocked_filtering") or 0)
                result["queries"] = int(data.get("num_dns_queries") or 0)
                # AdGuard's history arrays, oldest first, in hours or days.
                result["timeUnits"] = str(data.get("time_units") or "hours")
                result["blockedSeries"] = [int(v or 0) for v in (data.get("blocked_filtering") or [])][-90:]
                result["queriesSeries"] = [int(v or 0) for v in (data.get("dns_queries") or [])][-90:]
            except Exception:
                pass
        self._stats_cache = (now, result)
        return result

    def _kick(self, client_id: str) -> dict[str, Any]:
        self.wg.delete(client_id)
        self.store.forget_client(client_id, block=False)
        self.profiles.forget(client_id)
        return {"ok": True, "clientId": client_id}

    def _block(self, client_id: str) -> dict[str, Any]:
        self.wg.delete(client_id)
        self.store.forget_client(client_id, block=True)
        return {"ok": True, "clientId": client_id, "blocked": True}

    def _enroll(self, data: dict[str, Any]) -> dict[str, Any]:
        code = str(data.get("code") or "")
        device = safe_name(str(data.get("deviceName") or "device"), "device")
        public_key = str(data.get("publicKey") or "").strip()
        claim = self.store.claim_group(code, device, public_key)
        if not claim["fresh"]:
            existing = claim["device"]
            if not existing.get("clientId"):
                raise ApiError(409, "enroll_incomplete", "That device started enrolling and didn't finish. Try again.")
            config = self.wg.configuration(str(existing["clientId"]))
            session = session_from_config(config)
            session["clientId"] = str(existing["clientId"])
            session["serverName"] = self.settings.server_name
            return session
        try:
            session = self.wg.enroll(device, public_key)
        except Exception:
            # Any failure must release the claim, or the device can never retry.
            self.store.drop_claim(public_key)
            raise
        self.store.finish_claim(public_key, str(session["clientId"]))
        self.maybe_auto_admin(str(session["clientId"]), device)
        session["serverName"] = self.settings.server_name
        return session


def install_device_public_key(db_path: Path, client_id: str, public_key: str) -> None:
    if not db_path.exists():
        raise WgEasyError(f"WireGuard database not found at {db_path}.")
    connection = sqlite3.connect(db_path, timeout=5)
    try:
        cursor = connection.execute(
            # wg-easy 15 declares private_key NOT NULL. An empty string keeps the
            # server from ever holding the device's private key.
            "UPDATE clients_table SET public_key = ?, private_key = '' WHERE id = ?",
            (public_key, int(client_id)),
        )
        if cursor.rowcount != 1:
            raise WgEasyError("Could not attach the device key to the new peer.")
        connection.commit()
    finally:
        connection.close()


def session_from_config(config: str) -> dict[str, Any]:
    fields: dict[str, str] = {}
    for raw in config.splitlines():
        line = raw.strip()
        if not line or line.startswith("#") or line.startswith("[") or "=" not in line:
            continue
        key, value = line.split("=", 1)
        fields[key.strip()] = value.strip()
    required = ("Address", "PublicKey", "Endpoint", "AllowedIPs")
    if any(not fields.get(key) for key in required):
        raise WgEasyError("The peer was created, but its session details were incomplete.")
    return {
        "address": fields["Address"],
        "dns": fields.get("DNS", "10.8.0.1"),
        "serverPublicKey": fields["PublicKey"],
        "presharedKey": fields.get("PresharedKey", ""),
        "endpoint": fields["Endpoint"],
        "allowedIps": fields["AllowedIPs"],
        "persistentKeepalive": int(fields.get("PersistentKeepalive") or "25"),
        "mtu": int(fields.get("MTU") or "1420"),
    }


def friend_message(server_name: str, link: str, web: str = "") -> str:
    if web:
        return (
            f"Join my {server_name} VPN: tap this link, install GhostVPN, open it and you're connected.\n\n"
            f"{web}\n\n"
            "It works once and expires in a few days. Don't post it anywhere public."
        )
    return (
        f"Here's your {server_name} tunnel. In the GhostVPN app, choose Add a tunnel and paste this:\n\n"
        f"{link}\n\n"
        "It's just for you. Don't post it anywhere public."
    )


def make_handler(app: App) -> type[BaseHTTPRequestHandler]:
    class Handler(BaseHTTPRequestHandler):
        protocol_version = "HTTP/1.1"

        def do_GET(self) -> None:  # noqa: N802
            self._dispatch()

        def do_POST(self) -> None:  # noqa: N802
            self._dispatch()

        def do_PUT(self) -> None:  # noqa: N802
            self._dispatch()

        def do_DELETE(self) -> None:  # noqa: N802
            self._dispatch()

        def log_message(self, fmt: str, *args: Any) -> None:
            # Access log without request bodies, so invite codes never land here.
            print(f"{self.address_string()} {fmt % args}", flush=True)

        def do_HEAD(self) -> None:  # noqa: N802
            self._dispatch()

        def _send_page(self, status: int, ctype: str, extra: dict[str, str], raw: bytes) -> None:
            self.send_response(status)
            self.send_header("Content-Type", ctype)
            self.send_header("Content-Length", str(len(raw)))
            for key, value in extra.items():
                self.send_header(key, value)
            self.end_headers()
            if self.command != "HEAD":
                self.wfile.write(raw)

        def _dispatch(self) -> None:
            path = self.path.split("?", 1)[0].rstrip("/") or "/"
            if self.command in ("GET", "HEAD") and (path.startswith("/i/") or path.startswith("/.well-known/")):
                forwarded_for = (self.headers.get("X-Forwarded-For") or "").split(",")[0].strip()
                result = app.page(path, {k: v for k, v in self.headers.items()}, forwarded_for or self.client_address[0])
                if result is not None:
                    self._send_page(*result)
                    return
            if self.command == "GET" and path == "/v1/speedtest":
                try:
                    app.limiter.check(f"speed:{self.client_address[0]}")
                except ApiError as exc:
                    self._send(exc.status, {"error": exc.code, "message": exc.message})
                    return
                query = self.path.split("?", 1)[1] if "?" in self.path else ""
                nbytes = 2_000_000
                for part in query.split("&"):
                    if part.startswith("bytes="):
                        try:
                            nbytes = max(32_768, min(int(part.split("=", 1)[1]), 8_000_000))
                        except ValueError:
                            nbytes = 2_000_000
                payload = b"\0" * nbytes
                self.send_response(200)
                self.send_header("Content-Type", "application/octet-stream")
                self.send_header("Content-Length", str(len(payload)))
                self.send_header("Cache-Control", "no-store")
                self.end_headers()
                self.wfile.write(payload)
                return
            length = int(self.headers.get("Content-Length", "0") or 0)
            limit = 4_000_000 if path == "/v1/speedtest" else MAX_BODY
            if length > limit:
                self._send(413, {"error": "too_large", "message": "That request is too large."})
                return
            body = self.rfile.read(length) if length else b""
            headers = {key: value for key, value in self.headers.items()}
            forwarded = (self.headers.get("X-Forwarded-For") or "").split(",")[0].strip()
            client_ip = forwarded or self.client_address[0]
            status, payload = app.handle(self.command, self.path, headers, body, client_ip)
            self._send(status, payload)

        def _send(self, status: int, payload: dict[str, Any]) -> None:
            raw = json.dumps(payload).encode("utf-8")
            self.send_response(status)
            self.send_header("Content-Type", "application/json; charset=utf-8")
            self.send_header("Content-Length", str(len(raw)))
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            self.wfile.write(raw)

    return Handler


def serve(app: App) -> None:
    server = ThreadingHTTPServer((app.settings.listen, app.settings.listen_port), make_handler(app))
    print(
        f"GhostVPN API listening on {app.settings.listen}:{app.settings.listen_port}",
        flush=True,
    )
    server.serve_forever()


def main() -> None:
    settings = Settings.from_env()
    store = InviteStore(settings.data_path)
    if settings.bootstrap_group_code:
        store.ensure_group(settings.bootstrap_group_code)
    app = App(settings, store, WgEasyClient(settings))

    def caps() -> None:
        while True:
            time.sleep(60)
            try:
                app.enforce_caps()
            except Exception as exc:  # keep the loop alive
                print(f"cap check failed: {exc}", flush=True)

    threading.Thread(target=caps, name="caps", daemon=True).start()
    serve(app)


if __name__ == "__main__":
    main()
