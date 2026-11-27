#!/usr/bin/env python3
"""Create, list, and revoke GhostVPN invites from the server.

Reads secrets written by install.sh and talks to the local HTTPS API.
"""

from __future__ import annotations

import argparse
import json
import ssl
import sys
import urllib.error
import urllib.request
from pathlib import Path


def load_env(path: Path) -> dict[str, str]:
    values: dict[str, str] = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        stripped = line.strip()
        if not stripped or stripped.startswith("#") or "=" not in stripped:
            continue
        key, raw = stripped.split("=", 1)
        values[key.strip()] = raw.strip().strip("'").strip('"')
    return values


def request(root: Path, method: str, path: str, body: dict | None = None) -> dict:
    api_env = load_env(root / "secrets" / "api.env")
    public = load_env(root / ".env")
    token = api_env["ADMIN_TOKEN"]
    port = public.get("API_PORT", "8443")
    url = f"https://127.0.0.1:{port}{path}"
    data = None if body is None else json.dumps(body).encode("utf-8")
    req = urllib.request.Request(
        url,
        data=data,
        method=method,
        headers={
            "Authorization": f"Bearer {token}",
            "Content-Type": "application/json",
            "Accept": "application/json",
        },
    )
    context = ssl.create_default_context(cafile=str(root / "secrets" / "server.crt"))
    try:
        with urllib.request.urlopen(req, context=context, timeout=20) as response:
            return json.loads(response.read().decode("utf-8"))
    except urllib.error.HTTPError as exc:
        detail = exc.read().decode("utf-8", "replace")
        try:
            payload = json.loads(detail)
            message = payload.get("message", detail)
        except json.JSONDecodeError:
            message = detail
        raise SystemExit(f"ghostvpn: {message}") from exc
    except urllib.error.URLError as exc:
        raise SystemExit(
            "ghostvpn: the invite API isn't answering on this machine yet. "
            f"Check `docker compose ps` in {root}. ({exc.reason})"
        ) from exc


def cmd_create(args: argparse.Namespace) -> int:
    payload = request(
        args.root,
        "POST",
        "/v1/admin/invites",
        {"label": args.label, "maxUses": args.uses, "expiresInDays": args.days},
    )
    print(payload["message"])
    print()
    print(f"Code: {payload['code']}")
    print(f"Uses: {payload['maxUses']}")
    return 0


def cmd_list(args: argparse.Namespace) -> int:
    payload = request(args.root, "GET", "/v1/admin/invites")
    invites = payload.get("invites", [])
    if not invites:
        print("No invites yet. Create one with: ghostvpn-invite.sh create \"Sam\"")
        return 0
    for item in invites:
        state = "expired" if item["expired"] else f"{item['uses']}/{item['maxUses']} used"
        print(f"{item['prefix']}…  {item['label']}  {state}")
    return 0


def cmd_revoke(args: argparse.Namespace) -> int:
    payload = request(args.root, "DELETE", f"/v1/admin/invites/{args.code}")
    revoked = payload["revoked"]
    print(f"Revoked {revoked['label']} ({revoked['prefix']}…).")
    print("If they already redeemed it, also delete that device in the dashboard.")
    return 0


def main(argv: list[str] | None = None) -> int:
    parser = argparse.ArgumentParser(description="Manage GhostVPN invite codes")
    parser.add_argument("--root", type=Path, required=True)
    sub = parser.add_subparsers(dest="command", required=True)

    create = sub.add_parser("create", help="make an invite and print a message you can send")
    create.add_argument("label", help="who this is for, for example 'Sam phone'")
    create.add_argument("--uses", type=int, default=2, help="how many devices can redeem it (default 2)")
    create.add_argument("--days", type=int, default=30, help="days until it expires (0 = never)")
    create.set_defaults(func=cmd_create)

    listing = sub.add_parser("list", help="show invites without revealing the codes")
    listing.set_defaults(func=cmd_list)

    revoke = sub.add_parser("revoke", help="delete an unused or live invite code")
    revoke.add_argument("code", help="full code or its 4-character prefix")
    revoke.set_defaults(func=cmd_revoke)

    args = parser.parse_args(argv)
    return int(args.func(args))


if __name__ == "__main__":
    raise SystemExit(main())
