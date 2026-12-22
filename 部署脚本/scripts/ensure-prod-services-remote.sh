#!/usr/bin/env bash
# 正式机断电/进程意外退出后：nginx + poi + pva + desktop-agent 逐项自检，只拉起挂掉的
set -euo pipefail

DEPLOY_DIR="${DEPLOY_DIR:-/home/l/local/budget}"
SCRIPT_DIR="${SCRIPT_DIR:-$DEPLOY_DIR/scripts}"
NGINX_PORT="${NGINX_PORT:-80}"

strip_cr() { printf '%s' "${1//$'\r'/}"; }

log() { echo "[ensure-prod] $*"; }

LOCK_LIB="$SCRIPT_DIR/lib-deploy-lock.sh"
ENSURE_LOCK_HELD=0
if [[ -f "$LOCK_LIB" ]]; then
  # shellcheck source=lib-deploy-lock.sh
  source "$LOCK_LIB"
  if deploy_lock_is_active; then
    log "skip: deploy/maintenance in progress ($(deploy_lock_summary))"
    exit 0
  fi
  if deploy_lock_acquire "ensure-prod-services"; then
    ENSURE_LOCK_HELD=1
    trap deploy_lock_release EXIT
  fi
fi

nginx_healthy() {
  if curl -sf --max-time 5 -o /dev/null "http://127.0.0.1:${NGINX_PORT}/" 2>/dev/null; then
    return 0
  fi
  ss -ltn 2>/dev/null | grep -q ":${NGINX_PORT} "
}

ensure_nginx() {
  if nginx_healthy; then
    log "nginx OK on :${NGINX_PORT}"
    return 0
  fi
  log "nginx DOWN on :${NGINX_PORT}, trying systemctl start nginx ..."
  if command -v systemctl >/dev/null 2>&1; then
    if sudo -n systemctl start nginx 2>/dev/null; then
      sleep 2
    elif systemctl start nginx 2>/dev/null; then
      sleep 2
    fi
  elif command -v service >/dev/null 2>&1; then
    sudo service nginx start 2>/dev/null || service nginx start 2>/dev/null || true
    sleep 2
  fi
  if nginx_healthy; then
    log "nginx recovered"
    return 0
  fi
  log "WARN: nginx still down (static /main/ may 502; check systemctl status nginx)"
  return 1
}

run_child() {
  local name="$1"
  local path="$2"
  if [[ ! -f "$path" ]]; then
    log "ERROR: missing $name at $path"
    return 1
  fi
  chmod +x "$path" || true
  DEPLOY_DIR="$DEPLOY_DIR" SCRIPT_DIR="$SCRIPT_DIR" DEPLOY_MAINTENANCE_OK=1 bash "$path"
}

log "DEPLOY_DIR=$DEPLOY_DIR SCRIPT_DIR=$SCRIPT_DIR"

nginx_ok=0
ensure_nginx && nginx_ok=1 || nginx_ok=0

both_ok=0
if run_child "ensure-both" "$SCRIPT_DIR/ensure-both-services-remote.sh"; then
  both_ok=1
fi

agent_ok=0
if run_child "ensure-agent" "$SCRIPT_DIR/ensure-agent-services-remote.sh"; then
  agent_ok=1
fi

echo "===SUMMARY==="
echo "nginx_ok=$nginx_ok poi_pva_ok=$both_ok agent_ok=$agent_ok"

if [[ "$both_ok" -ne 1 ]]; then
  log "ERROR: poi and/or pva still unhealthy"
  exit 1
fi
if [[ "$agent_ok" -ne 1 ]]; then
  log "ERROR: agent stack still unhealthy"
  exit 1
fi
if [[ "$nginx_ok" -ne 1 ]]; then
  log "WARN: nginx not healthy but java backends are up"
  exit 2
fi

log "OK nginx + poi + pva + agent"