#!/usr/bin/env bash
# Agent 一键停止（Linux / Ubuntu）
# 跨平台请用：python3 run.py stop
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
exec bash "$ROOT/scripts/ubuntu/stop.sh" "$@"
