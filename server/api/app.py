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
import hashlib
import hmac
import json
import os
import re
import secrets
import threading
import time
import urllib.error
import urllib.request
from dataclasses import dataclass
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from typing import Any, Callable
from urllib.parse import urlparse

CODE_RE = re.compile(r"^[A-Z0-9]{4}(?:-[A-Z0-9]{4}){2}$")
ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
NAME_RE = re.compile(r"[^A-Za-z0-9._-]+")
MAX_BODY = 8192
VERSION = "1.0.0"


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
    listen: str = "0.0.0.0"
    listen_port: int = 8080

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
            listen=os.environ.get("LISTEN", "0.0.0.0"),
            listen_port=int(os.environ.get("LISTEN_PORT", "8080")),
        )


def new_code() -> str:
    groups = []
    for _ in range(3):
        groups.append("".join(secrets.choice(ALPHABET) for _ in range(4)))
    return "-".join(groups)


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


class InviteStore:
    def __init__(self, path: Path) -> None:
        self.path = path
        self._lock = threading.Lock()
        self._invites: list[dict[str, Any]] = []
        self._load()

    def _load(self) -> None:
        if not self.path.exists():
            self._invites = []
            return
        data = json.loads(self.path.read_text(encoding="utf-8"))
        self._invites = list(data.get("invites", []))

    def _save(self) -> None:
        self.path.parent.mkdir(parents=True, exist_ok=True)
        payload = json.dumps({"version": 1, "invites": self._invites}, indent=2)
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


class WgEasyClient:
    def __init__(self, settings: Settings, opener: Callable[..., Any] | None = None) -> None:
        self.settings = settings
        token = base64.b64encode(
            f"{settings.wg_easy_username}:{settings.wg_easy_password}".encode("utf-8")
        ).decode("ascii")
        self._auth = f"Basic {token}"
        self._open = opener or urllib.request.urlopen

    def create(self, name: str) -> str:
        payload = self._request("POST", "/api/client", {"name": name})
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

    def delete(self, client_id: str) -> None:
        try:
            self._request("DELETE", f"/api/client/{client_id}", None)
        except WgEasyError:
            return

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


class App:
    def __init__(self, settings: Settings, store: InviteStore, wg: Any, limiter: RateLimiter | None = None) -> None:
        self.settings = settings
        self.store = store
        self.wg = wg
        self.limiter = limiter or RateLimiter()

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
        if route == "/v1/redeem" and method == "POST":
            self.limiter.check(client_ip)
            return self._redeem(self._json(body))
        if route == "/v1/admin/invites" and method == "GET":
            self._require_admin(headers)
            return {"invites": self.store.list_public()}
        if route == "/v1/admin/invites" and method == "POST":
            self._require_admin(headers)
            return self._create(self._json(body))
        if route.startswith("/v1/admin/invites/") and method == "DELETE":
            self._require_admin(headers)
            code = route.rsplit("/", 1)[-1]
            return {"revoked": self.store.revoke(code)}
        raise ApiError(404, "not_found", "No such GhostVPN API route.")

    def _require_admin(self, headers: dict[str, str]) -> None:
        expected = f"Bearer {self.settings.admin_token}"
        got = headers.get("authorization") or headers.get("Authorization") or ""
        if not hmac.compare_digest(got, expected):
            raise ApiError(401, "unauthorized", "Admin token missing or wrong.")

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
        return {
            "code": code,
            "label": label,
            "maxUses": max_uses,
            "expiresAt": expires_at,
            "invite": link,
            "message": friend_message(self.settings.server_name, link),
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


def friend_message(server_name: str, link: str) -> str:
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

        def do_DELETE(self) -> None:  # noqa: N802
            self._dispatch()

        def log_message(self, fmt: str, *args: Any) -> None:
            # Access log without request bodies, so invite codes never land here.
            print(f"{self.address_string()} {fmt % args}", flush=True)

        def _dispatch(self) -> None:
            length = int(self.headers.get("Content-Length", "0") or 0)
            if length > MAX_BODY:
                self._send(413, {"error": "too_large", "message": "That request is too large."})
                return
            body = self.rfile.read(length) if length else b""
            headers = {key: value for key, value in self.headers.items()}
            status, payload = app.handle(self.command, self.path, headers, body, self.client_address[0])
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
    app = App(settings, store, WgEasyClient(settings))
    serve(app)


if __name__ == "__main__":
    main()
