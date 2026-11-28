#!/usr/bin/env python3
"""Write GhostVPN's generated config into an install prefix.

Pure file generation: no packages, no firewall, no Docker. install.sh calls
this, and the unit tests call it too.
"""

from __future__ import annotations

import argparse
import os
import re
import secrets
import shutil
import subprocess
import sys
from pathlib import Path

ALPHABET = "abcdefghijkmnopqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789"
HOST_RE = re.compile(
    r"^(?:(?:25[0-5]|2[0-4]\d|1?\d?\d)(?:\.(?:25[0-5]|2[0-4]\d|1?\d?\d)){3}|(?:[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?\.)+[A-Za-z]{2,})$"
)
IP_RE = re.compile(r"^(?:25[0-5]|2[0-4]\d|1?\d?\d)(?:\.(?:25[0-5]|2[0-4]\d|1?\d?\d)){3}$")


class RenderError(Exception):
    pass


def secret(length: int = 22) -> str:
    return "".join(secrets.choice(ALPHABET) for _ in range(length))


def valid_host(value: str) -> bool:
    if not value or value.upper() in {"CHANGE_ME", "REPLACE_WITH_PUBLIC_IP_OR_DNS"}:
        return False
    if value in {"0.0.0.0", "127.0.0.1", "localhost"}:
        return False
    return bool(HOST_RE.match(value))


def parse_env(path: Path) -> dict[str, str]:
    if not path.exists():
        return {}
    values: dict[str, str] = {}
    for line in path.read_text(encoding="utf-8").splitlines():
        stripped = line.strip()
        if not stripped or stripped.startswith("#") or "=" not in stripped:
            continue
        key, raw = stripped.split("=", 1)
        values[key.strip()] = raw.strip().strip("'").strip('"')
    return values


def write_env(path: Path, values: dict[str, str], mode: int = 0o600) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    body = "".join(f"{key}={value}\n" for key, value in values.items())
    path.write_text(body, encoding="utf-8")
    os.chmod(path, mode)


def bcrypt_hash(password: str) -> str:
    try:
        import bcrypt
    except ImportError as exc:
        raise RenderError(
            "python3-bcrypt is not installed. On Ubuntu: sudo apt-get install -y python3-bcrypt"
        ) from exc
    return bcrypt.hashpw(password.encode("utf-8"), bcrypt.gensalt(rounds=12)).decode("utf-8")


def san_for(host: str) -> str:
    names = ["IP:127.0.0.1", "DNS:localhost", "DNS:ghostvpn"]
    if IP_RE.match(host):
        names.insert(0, f"IP:{host}")
    else:
        names.insert(0, f"DNS:{host}")
    return ",".join(names)


def generate_cert(cert: Path, key: Path, host: str) -> str:
    cert.parent.mkdir(parents=True, exist_ok=True)
    subprocess.check_call(
        [
            "openssl",
            "req",
            "-x509",
            "-newkey",
            "rsa:2048",
            "-sha256",
            "-keyout",
            str(key),
            "-out",
            str(cert),
            "-days",
            "825",
            "-nodes",
            "-subj",
            "/CN=GhostVPN",
            "-addext",
            f"subjectAltName={san_for(host)}",
        ],
        stdout=subprocess.DEVNULL,
        stderr=subprocess.DEVNULL,
    )
    os.chmod(key, 0o600)
    os.chmod(cert, 0o644)
    return fingerprint(cert)


def fingerprint(cert: Path) -> str:
    out = subprocess.check_output(
        ["openssl", "x509", "-in", str(cert), "-noout", "-fingerprint", "-sha256"],
        text=True,
    )
    return out.strip().split("=", 1)[1].replace(":", "").lower()


def copy_static(repo: Path, prefix: Path) -> None:
    mapping = {
        repo / "docker-compose.yml": prefix / "docker-compose.yml",
        repo / "Caddyfile": prefix / "Caddyfile",
        repo / "api" / "Dockerfile": prefix / "api" / "Dockerfile",
        repo / "api" / "app.py": prefix / "api" / "app.py",
        repo / "ghostvpn-invite.sh": prefix / "ghostvpn-invite.sh",
        repo / "lib" / "invite_cli.py": prefix / "invite_cli.py",
    }
    for src, dest in mapping.items():
        if not src.exists():
            raise RenderError(f"missing source file {src}")
        dest.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(src, dest)
    os.chmod(prefix / "ghostvpn-invite.sh", 0o755)
    (prefix / "data").mkdir(parents=True, exist_ok=True)
    # Optional one-tap https invite links: a *.caddy site file goes here.
    (prefix / "caddy-sites").mkdir(parents=True, exist_ok=True)
    example = repo / "caddy-sites" / "invite.caddy.example"
    if example.exists():
        shutil.copyfile(example, prefix / "caddy-sites" / "invite.caddy.example")
    (prefix / "adguard" / "work").mkdir(parents=True, exist_ok=True)
    (prefix / "adguard" / "conf").mkdir(parents=True, exist_ok=True)


def render_adguard(repo: Path, dest: Path, username: str, password: str) -> None:
    template = (repo / "adguard" / "AdGuardHome.yaml.tpl").read_text(encoding="utf-8")
    hashed = bcrypt_hash(password)
    rendered = template.replace("__ADMIN_USER__", username).replace("__PASSWORD_HASH__", hashed)
    dest.parent.mkdir(parents=True, exist_ok=True)
    dest.write_text(rendered, encoding="utf-8")
    os.chmod(dest, 0o600)


def oracle_doc(host: str, wg_port: int, ui_port: int, api_port: int) -> str:
    return f"""Oracle Cloud VCN security list — ingress rules for {host}

The VM has two front doors. install.sh opens ufw and iptables on the Ubuntu
box. Oracle's VCN security list is a separate firewall in front of the VM.
Both have to allow a port or the packet never arrives.

In the console: Networking → Virtual cloud networks → your VCN → Security
Lists → the list attached to this subnet → Add Ingress Rules.

Add one rule per row. Leave the source type as CIDR, and leave stateful ticked.

  Source CIDR     Protocol   Destination port   What it is
  0.0.0.0/0       UDP        {wg_port:<16}  WireGuard tunnel
  0.0.0.0/0       TCP        {ui_port:<16}  GhostVPN dashboard (HTTPS, password)
  0.0.0.0/0       TCP        {api_port:<16}  Invite API (HTTPS)
  0.0.0.0/0       TCP        22                SSH (you already have this)

Do not add port 53. DNS is only reachable inside the tunnel.
Do not add port 3000. The AdGuard admin page is bound to 127.0.0.1.

Narrow the dashboard and SSH rules to your home IP if you can
(for example 198.51.100.20/32). Leave WireGuard and the invite API open
to 0.0.0.0/0 so phones on mobile data can connect.

If the VM has a public IPv6 address, add the same rules for ::/0.

Reserve the public IP (Networking → IP Management → Reserved Public IPs)
so a reboot does not change {host}. If the address does change, re-run
install.sh --host THE-NEW-ADDRESS and send fresh invites. Old pins stop
matching after the certificate is regenerated.
"""


def credentials_text(
    *,
    host: str,
    prefix: Path,
    ui_port: int,
    api_port: int,
    ui_user: str,
    ui_password: str,
    adguard_password: str,
    api_token: str,
    group_code: str,
    fingerprint_hex: str,
    server_name: str,
) -> str:
    pretty = ":".join(fingerprint_hex[i : i + 2] for i in range(0, len(fingerprint_hex), 2))
    return f"""GhostVPN credentials
Keep this file private. It is root-only on the server.

Server name: {server_name}
Dashboard:   https://{host}:{ui_port}
Username:    {ui_user}
Password:    {ui_password}

The browser will warn that the certificate is self-signed. That is expected.
Compare the fingerprint with this one before you accept it:

  {pretty}

Invite API:  https://{host}:{api_port}
Admin token: {api_token}

Group code for the apps. Put this in ghostvpn.config.json as groupCode,
with certPin set to the fingerprint below (no colons), then rebuild.
Revoke it with: ghostvpn-invite.sh group revoke {group_code}

  {group_code}

AdGuard (ads and trackers), from the server itself or an SSH tunnel:
  ssh -L 3000:127.0.0.1:3000 ubuntu@{host}
  then open http://127.0.0.1:3000
  Username: {ui_user}
  Password: {adguard_password}

Add a friend, on the server:

  sudo {prefix}/ghostvpn-invite.sh create "Sam"

Send them the invite it prints. They paste it into the GhostVPN app.
"""


def render(args: argparse.Namespace) -> dict[str, str]:
    host = args.host.strip()
    if not valid_host(host):
        raise RenderError(
            f"'{host}' is not a public IPv4 address or DNS name. "
            "Pass the VM's reserved public IP, or a name that points at it."
        )
    for label, value in (
        ("wg-port", args.wg_port),
        ("ui-port", args.ui_port),
        ("api-port", args.api_port),
        ("adguard-port", args.adguard_port),
    ):
        if not 1 <= value <= 65535:
            raise RenderError(f"{label} must be between 1 and 65535")
    if len({args.wg_port, args.ui_port, args.api_port, args.adguard_port}) < 4:
        raise RenderError("the four ports have to be different")

    repo = Path(args.repo).resolve()
    prefix = Path(args.prefix).resolve()
    prefix.mkdir(parents=True, exist_ok=True)
    secrets_dir = prefix / "secrets"
    secrets_dir.mkdir(parents=True, exist_ok=True)
    os.chmod(secrets_dir, 0o700)

    existing_public = parse_env(prefix / ".env")
    existing_wg = parse_env(secrets_dir / "wg-easy.env")
    existing_api = parse_env(secrets_dir / "api.env")

    ui_password = args.ui_password or ("" if args.rotate else existing_wg.get("INIT_PASSWORD", ""))
    if not ui_password:
        ui_password = secret()
    api_token = "" if args.rotate else existing_api.get("ADMIN_TOKEN", "")
    if not api_token:
        api_token = secrets.token_hex(24)
    group_code = "" if args.rotate else existing_api.get("BOOTSTRAP_GROUP_CODE", "")
    if not group_code:
        alphabet = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        group_code = "-".join("".join(secrets.choice(alphabet) for _ in range(4)) for _ in range(4))
    adguard_password_path = secrets_dir / "adguard.password"
    adguard_password = args.adguard_password or ""
    if not adguard_password and not args.rotate and adguard_password_path.exists():
        adguard_password = adguard_password_path.read_text(encoding="utf-8").strip()
    if not adguard_password:
        adguard_password = secret()
    adguard_password_path.write_text(adguard_password + "\n", encoding="utf-8")
    os.chmod(adguard_password_path, 0o600)

    copy_static(repo, prefix)

    public_env = {
        "WG_HOST": host,
        "WG_PORT": str(args.wg_port),
        "UI_PORT": str(args.ui_port),
        "API_PORT": str(args.api_port),
        "ADGUARD_UI_PORT": str(args.adguard_port),
        "WG_DNS": "10.8.0.1",
        "WG_IPV4_CIDR": "10.8.0.0/24",
        "WG_IPV6_CIDR": "fd00:8::/64",
    }
    write_env(prefix / ".env", public_env)

    wg_env = {
        "INIT_ENABLED": "true",
        "INIT_USERNAME": args.ui_user,
        "INIT_PASSWORD": ui_password,
        "INIT_HOST": host,
        "INIT_PORT": str(args.wg_port),
        "INIT_DNS": "10.8.0.1",
        "INIT_IPV4_CIDR": "10.8.0.0/24",
        "INIT_IPV6_CIDR": "fd00:8::/64",
        "PORT": "51821",
        "INSECURE": "true",
    }
    write_env(secrets_dir / "wg-easy.env", wg_env)

    cert = secrets_dir / "server.crt"
    key = secrets_dir / "server.key"
    previous_host = existing_public.get("WG_HOST", "")
    if cert.exists() and key.exists() and previous_host == host and not args.rotate:
        pin = fingerprint(cert)
    else:
        pin = generate_cert(cert, key, host)

    api_env = {
        "WG_EASY_URL": "http://wg-easy:51821",
        "WG_EASY_USERNAME": args.ui_user,
        "WG_EASY_PASSWORD": ui_password,
        "ADMIN_TOKEN": api_token,
        "PUBLIC_HOST": host,
        "PUBLIC_API_PORT": str(args.api_port),
        "WG_PORT": str(args.wg_port),
        "SERVER_NAME": args.server_name,
        "CERT_SHA256": pin,
        "DATA_PATH": "/data/invites.json",
        "WG_DB_PATH": "/wireguard/wg-easy.db",
        "BOOTSTRAP_GROUP_CODE": group_code,
        "LISTEN": "0.0.0.0",
        "LISTEN_PORT": "8080",
        # AdGuard shares wg-easy's network namespace; the API reads its counters.
        "ADGUARD_URL": f"http://wg-easy:{args.adguard_port}",
        "ADGUARD_USERNAME": args.ui_user,
        "ADGUARD_PASSWORD": adguard_password,
        # Per-device names, avatars, admin flags and data caps.
        "PROFILES_PATH": "/data/profiles.json",
    }
    # Optional: the first enrolling device with one of these names becomes an admin, once.
    if args.auto_admin_names:
        api_env["AUTO_ADMIN_NAMES"] = args.auto_admin_names
    write_env(secrets_dir / "api.env", api_env)

    adguard_yaml = prefix / "adguard" / "conf" / "AdGuardHome.yaml"
    if not adguard_yaml.exists() or args.rotate:
        render_adguard(repo, adguard_yaml, args.ui_user, adguard_password)

    oracle = oracle_doc(host, args.wg_port, args.ui_port, args.api_port)
    (prefix / "ORACLE-SECURITY-LIST.txt").write_text(oracle, encoding="utf-8")

    creds = credentials_text(
        host=host,
        prefix=prefix,
        ui_port=args.ui_port,
        api_port=args.api_port,
        ui_user=args.ui_user,
        ui_password=ui_password,
        adguard_password=adguard_password,
        api_token=api_token,
        group_code=group_code,
        fingerprint_hex=pin,
        server_name=args.server_name,
    )
    cred_path = secrets_dir / "credentials.txt"
    cred_path.write_text(creds, encoding="utf-8")
    os.chmod(cred_path, 0o600)

    return {
        "host": host,
        "ui_password": ui_password,
        "api_token": api_token,
        "fingerprint": pin,
        "prefix": str(prefix),
    }


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description="Render GhostVPN config into a prefix")
    parser.add_argument("--prefix", required=True)
    parser.add_argument("--host", required=True)
    parser.add_argument("--repo", required=True, help="Path to the server/ directory")
    parser.add_argument("--ui-user", default="ghost")
    parser.add_argument("--ui-password", default="")
    parser.add_argument("--adguard-password", default="")
    parser.add_argument("--wg-port", type=int, default=51820)
    parser.add_argument("--ui-port", type=int, default=51821)
    parser.add_argument("--api-port", type=int, default=8443)
    parser.add_argument("--auto-admin-names", default=os.environ.get("AUTO_ADMIN_NAMES", ""), help="Comma-separated device names to auto-promote once")
    parser.add_argument("--adguard-port", type=int, default=3000)
    parser.add_argument("--server-name", default="GhostVPN London")
    parser.add_argument("--rotate", action="store_true")
    return parser


def main(argv: list[str] | None = None) -> int:
    args = build_parser().parse_args(argv)
    try:
        result = render(args)
    except RenderError as exc:
        print(f"ghostvpn: {exc}", file=sys.stderr)
        return 2
    print(f"Rendered GhostVPN config in {result['prefix']}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
