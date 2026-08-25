#!/usr/bin/env bash
# 兼容旧路径 -> scripts/ubuntu/stop.sh
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
exec bash "$ROOT/scripts/ubuntu/stop.sh" "$@"
