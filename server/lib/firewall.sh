#!/usr/bin/env bash
# Open GhostVPN's ports on the Ubuntu firewall. An OVH VPS has no second
# cloud firewall in front of this, so ufw and iptables are the whole story.
# Some other images (Oracle Ubuntu) REJECT new connections near the top of
# INPUT, and Docker has its own DOCKER-USER chain. Rules are inserted at the
# top so they win in either case.
#
#   firewall.sh --print --wg-port 51820 --ui-port 51821 --api-port 8443
#
# shellcheck shell=bash

set -euo pipefail

WG_PORT=51820
UI_PORT=51821
API_PORT=8443
SSH_PORT=22
PRINT_ONLY=0
SKIP_UFW=0

usage() {
  echo "Usage: firewall.sh [--print] [--skip-ufw] [--wg-port N] [--ui-port N] [--api-port N] [--ssh-port N]"
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --print) PRINT_ONLY=1; shift ;;
    --skip-ufw) SKIP_UFW=1; shift ;;
    --wg-port) WG_PORT="$2"; shift 2 ;;
    --ui-port) UI_PORT="$2"; shift 2 ;;
    --api-port) API_PORT="$2"; shift 2 ;;
    --ssh-port) SSH_PORT="$2"; shift 2 ;;
    -h|--help) usage; exit 0 ;;
    *) echo "unknown argument: $1" >&2; usage >&2; exit 2 ;;
  esac
done

run() {
  if [[ "$PRINT_ONLY" -eq 1 ]]; then
    printf '%s\n' "$*"
    return 0
  fi
  "$@"
}

ensure_accept() {
  local bin="$1"
  local proto="$2"
  local port="$3"
  local chain="$4"
  if [[ "$PRINT_ONLY" -eq 1 ]]; then
    echo "${bin} -C ${chain} -p ${proto} --dport ${port} -j ACCEPT || ${bin} -I ${chain} 1 -p ${proto} --dport ${port} -j ACCEPT"
    return 0
  fi
  if ! command -v "$bin" >/dev/null 2>&1; then
    echo "ghostvpn: ${bin} is not installed, skipping ${chain} ${proto}/${port}" >&2
    return 0
  fi
  if "$bin" -C "$chain" -p "$proto" --dport "$port" -j ACCEPT >/dev/null 2>&1; then
    return 0
  fi
  "$bin" -I "$chain" 1 -p "$proto" --dport "$port" -j ACCEPT
}

if [[ "$SKIP_UFW" -eq 0 ]]; then
  if [[ "$PRINT_ONLY" -eq 1 ]] || command -v ufw >/dev/null 2>&1; then
    # Docker forwards packets. UFW's default DROP on FORWARD would black-hole the tunnel.
    if [[ "$PRINT_ONLY" -eq 1 ]]; then
      echo "set DEFAULT_FORWARD_POLICY=ACCEPT in /etc/default/ufw"
    elif [[ -f /etc/default/ufw ]]; then
      if grep -q '^DEFAULT_FORWARD_POLICY=' /etc/default/ufw; then
        sed -i 's/^DEFAULT_FORWARD_POLICY=.*/DEFAULT_FORWARD_POLICY="ACCEPT"/' /etc/default/ufw
      else
        echo 'DEFAULT_FORWARD_POLICY="ACCEPT"' >> /etc/default/ufw
      fi
    fi
    run ufw allow "${SSH_PORT}/tcp"
    run ufw allow "${WG_PORT}/udp"
    run ufw allow "${UI_PORT}/tcp"
    run ufw allow "${API_PORT}/tcp"
    run ufw --force enable
  elif [[ "$PRINT_ONLY" -eq 0 ]]; then
    echo "ghostvpn: ufw is not installed, continuing with iptables only" >&2
  fi
fi

for proto_port in "udp:${WG_PORT}" "tcp:${UI_PORT}" "tcp:${API_PORT}" "tcp:${SSH_PORT}"; do
  proto="${proto_port%%:*}"
  port="${proto_port##*:}"
  ensure_accept iptables "$proto" "$port" INPUT
  ensure_accept ip6tables "$proto" "$port" INPUT
done

# Docker publishes 51820/51821/8443 through the FORWARD path. DOCKER-USER is
# the chain Docker documents for admin rules. It does not exist until Docker
# has started, so a miss here is not fatal; install.sh calls us again after.
for proto_port in "udp:${WG_PORT}" "tcp:${UI_PORT}" "tcp:${API_PORT}"; do
  proto="${proto_port%%:*}"
  port="${proto_port##*:}"
  if [[ "$PRINT_ONLY" -eq 1 ]]; then
    ensure_accept iptables "$proto" "$port" DOCKER-USER
    continue
  fi
  if iptables -nL DOCKER-USER >/dev/null 2>&1; then
    ensure_accept iptables "$proto" "$port" DOCKER-USER
  else
    echo "ghostvpn: DOCKER-USER is not loaded yet; skipping ${proto}/${port}" >&2
  fi
done

if [[ "$PRINT_ONLY" -eq 1 ]]; then
  echo "netfilter-persistent save"
elif command -v netfilter-persistent >/dev/null 2>&1; then
  netfilter-persistent save
elif [[ "$SKIP_UFW" -eq 0 ]] && command -v ufw >/dev/null 2>&1; then
  : # ufw reloads the INPUT rules at boot; Docker rebuilds DOCKER-USER itself.
else
  echo "ghostvpn: netfilter-persistent is not installed; iptables rules may reset on reboot" >&2
fi
