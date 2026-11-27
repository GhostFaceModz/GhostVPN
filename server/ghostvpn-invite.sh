#!/usr/bin/env bash
# Create, list, or revoke a GhostVPN invite.
#
# On the server, after install:
#   sudo /opt/ghostvpn/ghostvpn-invite.sh create "Sam"
#   sudo /opt/ghostvpn/ghostvpn-invite.sh list
#   sudo /opt/ghostvpn/ghostvpn-invite.sh revoke ABCD
#
# shellcheck shell=bash

set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

if [[ -f "${ROOT}/invite_cli.py" ]]; then
  CLI="${ROOT}/invite_cli.py"
elif [[ -f "${ROOT}/lib/invite_cli.py" ]]; then
  CLI="${ROOT}/lib/invite_cli.py"
else
  echo "ghostvpn: invite_cli.py is missing next to this script." >&2
  exit 1
fi

exec python3 "$CLI" --root "$ROOT" "$@"
