#!/usr/bin/env bash
# 在正式机当前用户 crontab 安装开机自启 + 每 10 分钟巡检（只补挂掉的进程）。
# 与 ubuntu-run 部署并行时：ensure 发现 $DEPLOY_DIR/.deploy-in-progress 会直接 skip。
set -euo pipefail

DEPLOY_DIR="${DEPLOY_DIR:-/home/l/local/budget}"
SCRIPT_DIR="${SCRIPT_DIR:-$DEPLOY_DIR/scripts}"
MARKER="# pmcReport-prod-watchdog"
WATCH_SCRIPT="$SCRIPT_DIR/ensure-prod-services-remote.sh"
LOG_FILE="$DEPLOY_DIR/logs/prod-watchdog.log"

strip_cr() { printf '%s' "${1//$'\r'/}"; }

log() { echo "[install-watchdog] $*"; }

if [[ ! -f "$WATCH_SCRIPT" ]]; then
  log "ERROR: missing $WATCH_SCRIPT — upload scripts first (ensure-prod-services.ps1)"
  exit 1
fi
chmod +x "$WATCH_SCRIPT" || true
mkdir -p "$(dirname "$LOG_FILE")"

BOOT_ONLY="${BOOT_ONLY:-0}"

REBOOT_LINE="@reboot sleep 180 && DEPLOY_DIR=$(strip_cr "$DEPLOY_DIR") SCRIPT_DIR=$(strip_cr "$SCRIPT_DIR") bash $(strip_cr "$WATCH_SCRIPT") >> $(strip_cr "$LOG_FILE") 2>&1"
PERIOD_LINE="*/10 * * * * DEPLOY_DIR=$(strip_cr "$DEPLOY_DIR") SCRIPT_DIR=$(strip_cr "$SCRIPT_DIR") bash $(strip_cr "$WATCH_SCRIPT") >> $(strip_cr "$LOG_FILE") 2>&1"

existing="$(crontab -l 2>/dev/null || true)"
filtered="$(printf '%s\n' "$existing" | grep -v "$MARKER" | grep -v 'ensure-prod-services-remote.sh' || true)"

{
  printf '%s\n' "$filtered" | sed '/^[[:space:]]*$/d'
  echo "$MARKER"
  echo "$REBOOT_LINE $MARKER"
  if [[ "$BOOT_ONLY" != "1" ]]; then
    echo "$PERIOD_LINE $MARKER"
  fi
} | crontab -

log "installed crontab entries:"
crontab -l | grep "$MARKER" || true
log "log file: $LOG_FILE"
log "OK watchdog cron active (@reboot + every 10 min)"