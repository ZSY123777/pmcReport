#!/usr/bin/env bash
# 兼容旧路径 -> scripts/ubuntu/start.sh
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
exec bash "$ROOT/scripts/ubuntu/start.sh" "$@"
