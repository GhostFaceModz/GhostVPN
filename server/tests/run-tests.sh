#!/usr/bin/env bash
# Lint and test the GhostVPN server scripts. Safe to run unprivileged.
# shellcheck shell=bash

set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
cd "$ROOT"

shellcheck \
  server/install.sh \
  server/ghostvpn-invite.sh \
  server/lib/firewall.sh \
  server/tests/run-tests.sh

python3 -m unittest discover -s server/lib -p 'test_*.py' -v
python3 -m unittest discover -s server/api -p 'test_*.py' -v

work="$(mktemp -d)"
trap 'rm -rf "$work"' EXIT

bash server/install.sh --dry-run --host 203.0.113.10 --prefix "${work}/prefix" --server-name "GhostVPN London"

test -s "${work}/prefix/docker-compose.yml"
test -s "${work}/prefix/Caddyfile"
test -s "${work}/prefix/api/app.py"
test -s "${work}/prefix/secrets/server.crt"
test -s "${work}/prefix/secrets/server.key"
grep -q 'WG_HOST=203.0.113.10' "${work}/prefix/.env"
grep -q '26.04' server/install.sh
grep -q 'docker.sources' server/install.sh
grep -q 'GHOSTVPN_REPO is optional' server/cloud-init.yaml
grep -q '51820' "${work}/prefix/ORACLE-SECURITY-LIST.txt"
grep -q '51821' "${work}/prefix/ORACLE-SECURITY-LIST.txt"
grep -q '8443' "${work}/prefix/ORACLE-SECURITY-LIST.txt"
grep -q 'INIT_DNS=10.8.0.1' "${work}/prefix/secrets/wg-easy.env"

plan="$(bash server/lib/firewall.sh --print --wg-port 51820 --ui-port 51821 --api-port 8443)"
echo "$plan" | grep -q 'ufw allow 51820/udp'
echo "$plan" | grep -q 'ufw allow 51821/tcp'
echo "$plan" | grep -q 'ufw allow 8443/tcp'
echo "$plan" | grep -q 'iptables -I INPUT 1 -p udp --dport 51820 -j ACCEPT'
echo "$plan" | grep -q 'DOCKER-USER'
echo "$plan" | grep -q 'ip6tables'

if command -v docker >/dev/null 2>&1 && docker compose version >/dev/null 2>&1; then
  (cd "${work}/prefix" && docker compose config >/dev/null)
  echo "docker compose config: ok"
else
  echo "docker compose is not installed; skipped compose validation"
fi

# A placeholder host must fail before any files are required.
if bash server/install.sh --dry-run --host REPLACE_WITH_PUBLIC_IP_OR_DNS --prefix "${work}/bad"; then
  echo "placeholder host was accepted" >&2
  exit 1
fi

echo "GhostVPN server tests passed"
