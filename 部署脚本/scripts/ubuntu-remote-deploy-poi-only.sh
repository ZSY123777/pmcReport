#!/usr/bin/env bash
# 只换 poi-service.jar 并重启 :8081。不碰前端 dist、pva、agent、secrets。
# 调用前 jar 已上传到 BACKEND_JAR_NEW_PATH（默认 $DEPLOY_DIR/jar/poi-service.jar.new）。
set -euo pipefail

DEPLOY_DIR="${DEPLOY_DIR:-/home/l/local/budget}"
CONFIG_FILE="${CONFIG_FILE:-$DEPLOY_DIR/deploy.config}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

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
      REMOTE_DIR|BACKEND_JAR_NAME)
        export "$key=$val"
        ;;
    esac
  done < "$CONFIG_FILE"
fi

DEPLOY_DIR="$(strip_cr "${REMOTE_DIR:-$DEPLOY_DIR}")"
JAR_NAME="$(strip_cr "${BACKEND_JAR_NAME:-poi-service.jar}")"
JAR_PATH="$DEPLOY_DIR/jar/$JAR_NAME"
NEW_JAR_PATH="$(strip_cr "${BACKEND_JAR_NEW_PATH:-$JAR_PATH.new}")"
TS="$(date +%Y%m%d%H%M%S)"
BACKUP_DIR="$DEPLOY_DIR/.rollback"
JAR_BAK_PATH="$BACKUP_DIR/$JAR_NAME.bak.$TS"
RESTART_SH="$SCRIPT_DIR/restart-poi-remote.sh"

log() { echo "[poi-only] $*"; }

LOCK_LIB="$SCRIPT_DIR/lib-deploy-lock.sh"
if [[ -f "$LOCK_LIB" ]]; then
  # shellcheck source=lib-deploy-lock.sh
  source "$LOCK_LIB"
  if ! deploy_lock_acquire "ubuntu-remote-deploy-poi-only.sh"; then
    exit 1
  fi
  trap deploy_lock_release EXIT
fi

if [[ ! -f "$RESTART_SH" ]]; then
  log "ERROR: missing $RESTART_SH"
  exit 1
fi
if [[ ! -f "$NEW_JAR_PATH" ]]; then
  log "ERROR: missing new jar: $NEW_JAR_PATH"
  exit 1
fi

new_jar_size="$(stat -c%s "$NEW_JAR_PATH" 2>/dev/null || echo 0)"
if [[ "${new_jar_size:-0}" -lt 20000000 ]]; then
  log "ERROR: new jar is ${new_jar_size} bytes (need spring-boot fat jar, typically 40MB+)"
  log "ERROR: live jar left unchanged"
  exit 1
fi

mkdir -p "$BACKUP_DIR" "$DEPLOY_DIR/jar" "$DEPLOY_DIR/logs"
if [[ -f "$JAR_PATH" ]]; then
  cp -f "$JAR_PATH" "$JAR_BAK_PATH"
  log "backed up $JAR_PATH -> $JAR_BAK_PATH"
fi
mv -f "$NEW_JAR_PATH" "$JAR_PATH"
log "swapped $JAR_PATH"

set +e
DEPLOY_DIR="$DEPLOY_DIR" bash "$RESTART_SH"
rc=$?
set -e
if [[ "$rc" -ne 0 ]]; then
  log "ERROR: restart failed (exit $rc), rolling back"
  if [[ -f "$JAR_BAK_PATH" ]]; then
    cp -f "$JAR_BAK_PATH" "$JAR_PATH"
    set +e
    DEPLOY_DIR="$DEPLOY_DIR" bash "$RESTART_SH"
    set -e
  fi
  exit 1
fi

log "OK poi-service only (frontend / pva / agent unchanged)"
