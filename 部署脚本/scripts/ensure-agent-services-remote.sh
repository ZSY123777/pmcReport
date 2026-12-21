#!/usr/bin/env bash
# 确保 desktop-agent（Executor :18080 + Agent :18081）在线；只重启挂掉的
set -euo pipefail

DEPLOY_DIR="${DEPLOY_DIR:-/home/l/local/budget}"
AGENT_DIR="${AGENT_DIR:-/home/l/local/desktop-agent}"
CONFIG_FILE="${CONFIG_FILE:-$DEPLOY_DIR/deploy.config}"
SCRIPT_DIR="${SCRIPT_DIR:-$DEPLOY_DIR/scripts}"
EXECUTOR_PORT="${EXECUTOR_PORT:-18080}"
AGENT_PORT="${AGENT_PORT:-18081}"

strip_cr() { printf '%s' "${1//$'\r'/}"; }

log() { echo "[ensure-agent] $*"; }

load_config() {
  [[ -f "$CONFIG_FILE" ]] || return 0
  while IFS= read -r line || [[ -n "$line" ]]; do
    line="$(strip_cr "$line")"
    line="${line%%#*}"
    line="${line#"${line%%[![:space:]]*}"}"
    line="${line%"${line##*[![:space:]]}"}"
    [[ -z "$line" || "$line" != *=* ]] && continue
    key="$(strip_cr "${line%%=*}")"
    val="$(strip_cr "${line#*=}")"
    case "$key" in
      REMOTE_DIR) DEPLOY_DIR="$(strip_cr "$val")" ;;
      REMOTE_AGENT_DIR) AGENT_DIR="$(strip_cr "$val")" ;;
    esac
  done < "$CONFIG_FILE"
}

read_ports_from_env() {
  local env_file="$AGENT_DIR/.env"
  [[ -f "$env_file" ]] || return 0
  while IFS= read -r line || [[ -n "$line" ]]; do
    line="${line//$'\r'/}"
    [[ -z "$line" || "$line" == \#* || "$line" != *=* ]] && continue
    key="${line%%=*}"
    val="${line#*=}"
    case "$key" in
      EXECUTOR_PORT) EXECUTOR_PORT="${val:-$EXECUTOR_PORT}" ;;
      AGENT_PORT) AGENT_PORT="${val:-$AGENT_PORT}" ;;
    esac
  done < "$env_file"
}

load_config
read_ports_from_env

executor_healthy() {
  curl -sf --max-time 5 "http://127.0.0.1:${EXECUTOR_PORT}/health" >/dev/null 2>&1
}

agent_healthy() {
  curl -sf --max-time 5 "http://127.0.0.1:${AGENT_PORT}/health" >/dev/null 2>&1
}

start_agent_stack() {
  local starter="$AGENT_DIR/ubuntu-remote-agent-start.sh"
  if [[ -f "$starter" ]]; then
    chmod +x "$starter" || true
    AGENT_DIR="$AGENT_DIR" bash "$starter"
    return $?
  fi
  if [[ -f "$SCRIPT_DIR/ubuntu-remote-agent-start.sh" ]]; then
    chmod +x "$SCRIPT_DIR/ubuntu-remote-agent-start.sh" || true
    AGENT_DIR="$AGENT_DIR" bash "$SCRIPT_DIR/ubuntu-remote-agent-start.sh"
    return $?
  fi
  log "ERROR: missing ubuntu-remote-agent-start.sh (AGENT_DIR=$AGENT_DIR)"
  return 1
}

log "check agent stack AGENT_DIR=$AGENT_DIR ports executor=${EXECUTOR_PORT} agent=${AGENT_PORT}"

if executor_healthy && agent_healthy; then
  log "executor + agent OK"
else
  log "executor_ok=$(executor_healthy && echo yes || echo no) agent_ok=$(agent_healthy && echo yes || echo no) -> starting agent ..."
  if ! start_agent_stack; then
    log "ERROR: agent start failed"
    exit 1
  fi
fi

echo "===SUMMARY==="
echo "executor_health=$(executor_healthy && echo 200 || echo 000)"
echo "agent_health=$(agent_healthy && echo 200 || echo 000)"

if ! executor_healthy || ! agent_healthy; then
  log "ERROR: agent stack still down"
  exit 1
fi

log "OK executor + agent healthy"