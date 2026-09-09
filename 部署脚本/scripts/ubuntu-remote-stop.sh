#!/usr/bin/env bash
# uploaded by ubuntu-run.ps1 to REMOTE_DIR/stop.sh
set -euo pipefail

CALLER_DEPLOY_DIR="${DEPLOY_DIR:-}"
CALLER_AGENT_DIR="${AGENT_DIR:-}"

DEPLOY_DIR="${DEPLOY_DIR:-/home/l/local/budget}"
AGENT_DIR="${AGENT_DIR:-/home/l/local/desktop-agent}"
JAR_NAME="${BACKEND_JAR_NAME:-poi-service.jar}"
CONFIG_FILE="${CONFIG_FILE:-$DEPLOY_DIR/deploy.config}"

strip_cr() {
  printf '%s' "${1//$'\r'/}"
}

if [[ -f "$CONFIG_FILE" ]]; then
  while IFS= read -r line || [[ -n "$line" ]]; do
    line="$(strip_cr "$line")"
    line="${line%%#*}"
    line="${line#"${line%%[![:space:]]*}"}"
    line="${line%"${line##*[![:space:]]}"}"
    [[ -z "$line" || "$line" != *=* ]] && continue
    key="$(strip_cr "${line%%=*}")"
    val="$(strip_cr "${line#*=}")"
    case "$key" in
      REMOTE_DIR|REMOTE_AGENT_DIR|BACKEND_JAR_NAME|PVA_JAR_NAME)
        export "$key=$val"
        ;;
    esac
  done < "$CONFIG_FILE"
fi

if [[ -n "$CALLER_DEPLOY_DIR" ]]; then
  DEPLOY_DIR="$(strip_cr "$CALLER_DEPLOY_DIR")"
elif [[ -n "${REMOTE_DIR:-}" ]]; then
  DEPLOY_DIR="$(strip_cr "$REMOTE_DIR")"
fi

if [[ -n "$CALLER_AGENT_DIR" ]]; then
  AGENT_DIR="$(strip_cr "$CALLER_AGENT_DIR")"
elif [[ -n "${REMOTE_AGENT_DIR:-}" ]]; then
  AGENT_DIR="$(strip_cr "$REMOTE_AGENT_DIR")"
fi

JAR_NAME="$(strip_cr "$JAR_NAME")"
PVA_JAR_NAME="$(strip_cr "${PVA_JAR_NAME:-pva-service.jar}")"

echo "[stop] DEPLOY_DIR=$DEPLOY_DIR AGENT_DIR=$AGENT_DIR"

if [[ -f "$DEPLOY_DIR/poi-service.pid" ]]; then
  kill "$(cat "$DEPLOY_DIR/poi-service.pid")" 2>/dev/null || true
  rm -f "$DEPLOY_DIR/poi-service.pid"
fi
pkill -f "$JAR_NAME" 2>/dev/null || true

if [[ -f "$DEPLOY_DIR/pva-service.pid" ]]; then
  kill "$(cat "$DEPLOY_DIR/pva-service.pid")" 2>/dev/null || true
  rm -f "$DEPLOY_DIR/pva-service.pid"
fi
pkill -f "$PVA_JAR_NAME" 2>/dev/null || true

if [[ -d "$AGENT_DIR" ]]; then
  if [[ -f "$AGENT_DIR/run.py" ]]; then
    python3 "$AGENT_DIR/run.py" stop || true
  elif [[ -f "$AGENT_DIR/scripts/ubuntu/stop.sh" ]]; then
    bash "$AGENT_DIR/scripts/ubuntu/stop.sh" || true
  fi
fi

echo "[stop] 完成"
