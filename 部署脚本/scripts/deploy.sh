#!/usr/bin/env bash
# compat entry -> ubuntu-remote-deploy.sh
ROOT="$(cd "$(dirname "$0")" && pwd)"
exec bash "$ROOT/ubuntu-remote-deploy.sh" "$@"
