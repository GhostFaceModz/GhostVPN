#!/usr/bin/env bash
# GhostVPN one-command installer.
#
# Primary target: OVHcloud VPS, Ubuntu 26.04, amd64, user ubuntu.
# Also runs on Ubuntu 24.04 and 22.04, amd64 or arm64. No git clone is required:
# this script only reads files next to itself.
#
#   sudo ./install.sh --host 203.0.113.10
#
# Dry run (no packages, no firewall, no Docker), used by the tests:
#
#   ./install.sh --dry-run --host 203.0.113.10 --prefix /tmp/ghostvpn
#
# shellcheck shell=bash

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=lib/firewall.sh
# firewall.sh is executed, not sourced, so a missing source directive is fine.

HOST=""
PREFIX="/opt/ghostvpn"
UI_USER="ghost"
UI_PASSWORD=""
WG_PORT="51820"
UI_PORT="51821"
API_PORT="8443"
ADGUARD_PORT="3000"
SERVER_NAME="GhostVPN London"
DRY_RUN=0
ROTATE=0
SKIP_FIREWALL=0

usage() {
  cat <<'EOF'
Usage: sudo ./install.sh --host PUBLIC_IP_OR_DNS [options]

Sets up a private GhostVPN on this machine: WireGuard (wg-easy dashboard),
AdGuard Home for ad and tracker blocking, an invite API, and nightly updates.

Options:
  --host HOST           Public IP or DNS name clients connect to (required first time)
  --prefix DIR          Install directory (default /opt/ghostvpn)
  --ui-user NAME        Dashboard and AdGuard username (default ghost)
  --ui-password PASS    Dashboard password (generated if you leave it out)
  --server-name NAME    Name shown in the apps (default "GhostVPN London")
  --wg-port N           WireGuard UDP port (default 51820)
  --ui-port N           Dashboard TCP port (default 51821)
  --api-port N          Invite API TCP port (default 8443)
  --dry-run             Write config only. Do not install packages or start Docker.
  --rotate              Generate new passwords and a new certificate
  --skip-firewall       Do not change ufw or iptables
  -h, --help            Show this help
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --host) HOST="$2"; shift 2 ;;
    --prefix) PREFIX="$2"; shift 2 ;;
    --ui-user) UI_USER="$2"; shift 2 ;;
    --ui-password) UI_PASSWORD="$2"; shift 2 ;;
    --server-name) SERVER_NAME="$2"; shift 2 ;;
    --wg-port) WG_PORT="$2"; shift 2 ;;
    --ui-port) UI_PORT="$2"; shift 2 ;;
    --api-port) API_PORT="$2"; shift 2 ;;
    --dry-run) DRY_RUN=1; shift ;;
    --rotate) ROTATE=1; shift ;;
    --skip-firewall) SKIP_FIREWALL=1; shift ;;
    -h|--help) usage; exit 0 ;;
    *) echo "ghostvpn: unknown argument: $1" >&2; usage >&2; exit 2 ;;
  esac
done

if [[ -z "$HOST" && -f "$PREFIX/.env" ]]; then
  # shellcheck disable=SC1091
  HOST="$(python3 - "$PREFIX/.env" <<'PY'
import sys
from pathlib import Path
for line in Path(sys.argv[1]).read_text().splitlines():
    if line.startswith("WG_HOST="):
        print(line.split("=", 1)[1])
        break
PY
)"
fi

if [[ -z "$HOST" ]]; then
  echo "ghostvpn: pass --host with this VM's public IP or DNS name." >&2
  exit 2
fi

if [[ "$DRY_RUN" -eq 0 && "${EUID}" -ne 0 ]]; then
  echo "ghostvpn: run this as root (sudo ./install.sh --host ...)." >&2
  exit 1
fi

log() {
  printf 'ghostvpn: %s\n' "$*"
}

install_packages() {
  export DEBIAN_FRONTEND=noninteractive
  apt-get update
  apt-get install -y ca-certificates curl openssl python3 python3-bcrypt \
    iptables ip6tables ufw unattended-upgrades gnupg
  echo 'iptables-persistent iptables-persistent/autosave_v4 boolean true' | debconf-set-selections
  echo 'iptables-persistent iptables-persistent/autosave_v6 boolean true' | debconf-set-selections
  apt-get install -y iptables-persistent
}

docker_codename() {
  local name
  name="$(sed -n 's/^UBUNTU_CODENAME=//p' /etc/os-release | head -n 1)"
  if [[ -z "$name" ]]; then
    name="$(sed -n 's/^VERSION_CODENAME=//p' /etc/os-release | head -n 1)"
  fi
  name="${name%\"}"
  name="${name#\"}"
  printf '%s' "$name"
}

install_docker_from_upstream() {
  local arch="$1"
  local codename="$2"
  install -m 0755 -d /etc/apt/keyrings
  if [[ ! -f /etc/apt/keyrings/docker.asc ]]; then
    curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
    chmod a+r /etc/apt/keyrings/docker.asc
  fi
  # deb822 works on Ubuntu 22.04, 24.04, and 26.04 (resolute).
  cat > /etc/apt/sources.list.d/docker.sources <<EOF
Types: deb
URIs: https://download.docker.com/linux/ubuntu
Suites: ${codename}
Components: stable
Architectures: ${arch}
Signed-By: /etc/apt/keyrings/docker.asc
EOF
  rm -f /etc/apt/sources.list.d/docker.list
  if ! apt-get update; then
    log "apt could not read Docker's repository for ${codename}"
    return 1
  fi
  if ! apt-cache show docker-ce >/dev/null 2>&1; then
    log "docker-ce is not published for Ubuntu ${codename} yet"
    return 1
  fi
  apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
}

install_docker() {
  if command -v docker >/dev/null 2>&1 && docker compose version >/dev/null 2>&1; then
    systemctl enable --now docker
    return 0
  fi
  local arch codename
  arch="$(dpkg --print-architecture)"
  codename="$(docker_codename)"
  if ! install_docker_from_upstream "$arch" "$codename"; then
    log "Using Ubuntu's docker.io packages instead of Docker's repository."
    rm -f /etc/apt/sources.list.d/docker.sources /etc/apt/sources.list.d/docker.list
    apt-get update
    apt-get install -y docker.io docker-compose-v2
  fi
  systemctl enable --now docker
  docker compose version >/dev/null
}

configure_sysctl() {
  cat > /etc/sysctl.d/99-ghostvpn.conf <<'EOF'
net.ipv4.ip_forward=1
net.ipv6.conf.all.forwarding=1
EOF
  sysctl --system >/dev/null
  if ! modprobe wireguard; then
    log "the wireguard kernel module did not load. wg-easy may still start, but check 'docker compose logs wg-easy' if it doesn't."
  fi
  echo wireguard > /etc/modules-load.d/wireguard.conf
}

configure_unattended_upgrades() {
  cat > /etc/apt/apt.conf.d/20auto-upgrades <<'EOF'
APT::Periodic::Update-Package-Lists "1";
APT::Periodic::Unattended-Upgrade "1";
EOF
  systemctl enable --now unattended-upgrades
}

render_config() {
  local -a cmd
  cmd=(
    python3 "$SCRIPT_DIR/lib/render_config.py"
    --prefix "$PREFIX"
    --host "$HOST"
    --repo "$SCRIPT_DIR"
    --ui-user "$UI_USER"
    --wg-port "$WG_PORT"
    --ui-port "$UI_PORT"
    --api-port "$API_PORT"
    --adguard-port "$ADGUARD_PORT"
    --server-name "$SERVER_NAME"
  )
  if [[ -n "$UI_PASSWORD" ]]; then
    cmd+=(--ui-password "$UI_PASSWORD")
  fi
  if [[ "$ROTATE" -eq 1 ]]; then
    cmd+=(--rotate)
  fi
  "${cmd[@]}"
}

apply_firewall() {
  local -a cmd
  cmd=(
    bash "$SCRIPT_DIR/lib/firewall.sh"
    --wg-port "$WG_PORT"
    --ui-port "$UI_PORT"
    --api-port "$API_PORT"
  )
  "${cmd[@]}"
}

wait_for_api() {
  local attempt
  attempt=0
  while [[ "$attempt" -lt 30 ]]; do
    attempt=$((attempt + 1))
    if curl --fail --silent --show-error \
      --cacert "$PREFIX/secrets/server.crt" \
      "https://127.0.0.1:${API_PORT}/v1/health" >/dev/null; then
      return 0
    fi
    sleep 2
  done
  return 1
}

if [[ "$DRY_RUN" -eq 1 ]]; then
  render_config
  log "dry run wrote config to ${PREFIX}"
  log "firewall plan:"
  bash "$SCRIPT_DIR/lib/firewall.sh" --print --wg-port "$WG_PORT" --ui-port "$UI_PORT" --api-port "$API_PORT"
  exit 0
fi

arch="$(dpkg --print-architecture)"
if [[ -r /etc/os-release ]]; then
  # shellcheck disable=SC1091
  . /etc/os-release
  case "${VERSION_ID:-}" in
    26.04)
      log "Ubuntu 26.04 (${VERSION_CODENAME:-resolute}) on ${arch}. This is the OVH VPS setup."
      ;;
    22.04|24.04)
      log "Ubuntu ${VERSION_ID} on ${arch}. Supported. The usual host is Ubuntu 26.04 on an OVH VPS."
      ;;
    *)
      log "Continuing on ${NAME:-Linux} ${VERSION_ID:-unknown} (${arch}). Written for Ubuntu 26.04, 24.04, and 22.04."
      ;;
  esac
else
  log "installing on ${arch}"
fi
if [[ "$arch" != "amd64" ]]; then
  log "An OVH VPS-2 is amd64. This machine is ${arch}. The container images are multi-arch, so the install continues."
fi

install_packages
install_docker
configure_sysctl
configure_unattended_upgrades
render_config

if [[ "$SKIP_FIREWALL" -eq 0 ]]; then
  apply_firewall
fi

log "starting containers"
(
  cd "$PREFIX"
  docker compose up -d --build --remove-orphans
)

if [[ "$SKIP_FIREWALL" -eq 0 ]]; then
  # Docker creates DOCKER-USER as it starts. Open the published ports there too.
  apply_firewall || log "firewall refresh after Docker reported a problem; check ufw status"
fi

ln -sfn "$PREFIX/ghostvpn-invite.sh" /usr/local/bin/ghostvpn-invite

if wait_for_api; then
  log "invite API is up"
else
  log "the invite API did not answer yet. Look at: cd ${PREFIX} && docker compose logs"
fi

echo
sed -n '1,80p' "$PREFIX/secrets/credentials.txt"
echo
echo "ufw and iptables on this machine now allow UDP ${WG_PORT}, TCP ${UI_PORT}, and TCP ${API_PORT}."
echo "An OVH VPS has no cloud security list. The OVH Network Firewall is off unless you turn it on."
echo "If you turn it on, allow those same three ports there too."
echo "On Oracle Cloud, also open the VCN security list described in:"
echo "  ${PREFIX}/ORACLE-SECURITY-LIST.txt"
echo
echo "wg-easy only reads INIT_HOST the first time it creates its database."
echo "If you change --host later, also set the host in the dashboard:"
echo "  Admin → Interface, and put the new address in the client endpoint."
echo
