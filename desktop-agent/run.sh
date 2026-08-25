#!/usr/bin/env bash
# Agent 一键启动（Linux / Ubuntu）
# 跨平台请用：python3 run.py start
set -euo pipefail
ROOT="$(cd "$(dirname "$0")" && pwd)"
exec bash "$ROOT/scripts/ubuntu/start.sh" "$@"
