#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/../.." && pwd)"

stop_pidfile() {
  local f="$1"
  if [[ -f "$f" ]]; then
    kill "$(cat "$f")" >/dev/null 2>&1 || true
    rm -f "$f"
  fi
}

stop_pidfile "$ROOT/data/executor.pid"
stop_pidfile "$ROOT/data/agent.pid"

if command -v fuser >/dev/null 2>&1; then
  fuser -k 18080/tcp >/dev/null 2>&1 || true
  fuser -k 18081/tcp >/dev/null 2>&1 || true
fi

echo "Stopped desktop-agent (18080/18081)"
