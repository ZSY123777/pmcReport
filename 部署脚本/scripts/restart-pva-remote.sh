#!/usr/bin/env bash
# uploaded by restart-pva-prod.ps1 / deploy-pva-jar-only.ps1
set -euo pipefail

DEPLOY_DIR="${DEPLOY_DIR:-/home/l/local/budget}"
CONFIG_FILE="${CONFIG_FILE:-$DEPLOY_DIR/deploy.config}"
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=lib-pva-autofetch-env.sh
if [[ -f "$SCRIPT_DIR/lib-pva-autofetch-env.sh" ]]; then
  # shellcheck disable=SC1091
  source "$SCRIPT_DIR/lib-pva-autofetch-env.sh"
fi
PVA_JAR_NAME="${PVA_JAR_NAME:-pva-service.jar}"
PVA_JAVA_OPTS="${PVA_JAVA_OPTS:--Xms256m -Xmx2g -Duser.timezone=Asia/Shanghai}"
SPRING_PROFILE="${SPRING_PROFILE:-prod}"
PVA_PORT="${PVA_SERVICE_PORT:-8082}"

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
      REMOTE_DIR|SPRING_PROFILE|PVA_JAR_NAME|PVA_SERVICE_PORT|PVA_JAVA_OPTS)
        export "$key=$val"
        ;;
    esac
  done < "$CONFIG_FILE"
fi

DEPLOY_DIR="$(strip_cr "${REMOTE_DIR:-$DEPLOY_DIR}")"
if declare -F load_pva_autofetch_config_vars >/dev/null 2>&1; then
  load_pva_autofetch_config_vars "$CONFIG_FILE"
fi
JAR_PATH="$DEPLOY_DIR/jar/$(strip_cr "${PVA_JAR_NAME:-pva-service.jar}")"
LOG_FILE="$DEPLOY_DIR/logs/pva-service.log"
PID_FILE="$DEPLOY_DIR/pva-service.pid"
PVA_JAVA_OPTS="$(strip_cr "${PVA_JAVA_OPTS:--Xms256m -Xmx2g -Duser.timezone=Asia/Shanghai}")"
if [[ " ${PVA_JAVA_OPTS} " != *" -Duser.timezone="* ]]; then
  PVA_JAVA_OPTS="${PVA_JAVA_OPTS} -Duser.timezone=Asia/Shanghai"
fi
SPRING_PROFILE="$(strip_cr "${SPRING_PROFILE:-prod}")"
PVA_PORT="$(strip_cr "${PVA_SERVICE_PORT:-8082}")"

log() { echo "[restart-pva] $*"; }

LOCK_LIB="$SCRIPT_DIR/lib-deploy-lock.sh"
if [[ -f "$LOCK_LIB" ]]; then
  # shellcheck source=lib-deploy-lock.sh
  source "$LOCK_LIB"
  if deploy_lock_is_active && [[ "${DEPLOY_MAINTENANCE_OK:-}" != "1" ]]; then
    log "ERROR: deploy/maintenance lock present, refuse pva restart ($(deploy_lock_summary))"
    exit 1
  fi
fi

port_listener_pids() {
  local port="$1"
  ss -ltnp 2>/dev/null | grep ":${port} " | sed -n 's/.*pid=\([0-9][0-9]*\).*/\1/p' | sort -u
}

stop_pva_processes() {
  local port="$1"
  local pid

  if [[ -f "$PID_FILE" ]]; then
    pid="$(cat "$PID_FILE" 2>/dev/null || true)"
    if [[ -n "$pid" ]]; then
      kill "$pid" 2>/dev/null || true
      sleep 1
      kill -9 "$pid" 2>/dev/null || true
    fi
    rm -f "$PID_FILE"
  fi

  # 必须杀掉所有 pva jar（含未占端口的僵尸进程，否则会继续用旧密码撞库）
  pkill -f "[p]va-service\.jar" 2>/dev/null || true
  pkill -f "[p]va-service.jar" 2>/dev/null || true
  sleep 2
  pkill -9 -f "[p]va-service\.jar" 2>/dev/null || true
  pkill -9 -f "[p]va-service.jar" 2>/dev/null || true
  sleep 1

  if command -v fuser >/dev/null 2>&1; then
    fuser -k "${port}/tcp" 2>/dev/null || true
  else
    for pid in $(port_listener_pids "$port"); do
      kill "$pid" 2>/dev/null || true
      kill -9 "$pid" 2>/dev/null || true
    done
  fi
  sleep 1

  if pgrep -f "[p]va-service\.jar" >/dev/null 2>&1; then
    log "WARN: still have pva-service.jar after stop:"
    pgrep -af "[p]va-service\.jar" || true
    pkill -9 -f "[p]va-service\.jar" 2>/dev/null || true
    sleep 1
  fi
}

port_in_use() {
  local port="$1"
  ss -ltn 2>/dev/null | grep -q ":${port} " && return 0
  return 1
}

wait_port_free() {
  local port="$1"
  local deadline=$(( $(date +%s) + 30 ))
  while port_in_use "$port"; do
    if [[ $(date +%s) -ge $deadline ]]; then
      log "ERROR: port :${port} still in use"
      ss -ltnp 2>/dev/null | grep ":${port}" || true
      return 1
    fi
    sleep 1
  done
  return 0
}

mkdir -p "$DEPLOY_DIR/logs"

if [[ ! -f "$JAR_PATH" ]]; then
  log "ERROR: jar not found: $JAR_PATH"
  exit 1
fi

log "stop old pva on :${PVA_PORT} ..."
stop_pva_processes "$PVA_PORT"
wait_port_free "$PVA_PORT"

log "start $JAR_PATH"
if [[ -f "$SCRIPT_DIR/lib-app-secrets-env.sh" ]]; then
  # shellcheck source=lib-app-secrets-env.sh
  source "$SCRIPT_DIR/lib-app-secrets-env.sh"
  load_app_secrets_env "$DEPLOY_DIR" || true
elif [[ -f "$DEPLOY_DIR/local-app-secrets.env" ]]; then
  # 禁止 source 含 ; 的 JDBC URL（会截断）；只按行解析 KEY=VAL
  while IFS= read -r line || [[ -n "$line" ]]; do
    line="${line//$'\r'/}"
    [[ -z "$line" || "$line" == \#* || "$line" != *=* ]] && continue
    key="${line%%=*}"
    val="${line#*=}"
    [[ "$key" =~ ^[A-Za-z_][A-Za-z0-9_]*$ ]] || continue
    printf -v "$key" '%s' "$val"
    export "$key"
  done < "$DEPLOY_DIR/local-app-secrets.env"
  log "loaded $DEPLOY_DIR/local-app-secrets.env (line-parse)"
else
  log "warn: missing local-app-secrets.env (PVA_DB_PASSWORD empty -> login fail)"
fi
log "DB env lens: PVA_DB_PASSWORD=${#PVA_DB_PASSWORD} POI_DB_PASSWORD=${#POI_DB_PASSWORD} MTR_DB_PASSWORD=${#MTR_DB_PASSWORD} PVA_DB_USER=${PVA_DB_USER:-}"
if [[ -z "${PVA_DB_PASSWORD:-}" ]]; then
  log "ERROR: PVA_DB_PASSWORD empty after secrets load — refuse to start"
  exit 1
fi
if declare -F apply_pva_autofetch_env >/dev/null 2>&1; then
  apply_pva_autofetch_env "$DEPLOY_DIR"
  log_pva_autofetch_env "restart-pva"
else
  export PVA_AUTO_FETCH_BOM_WATCH_DIR="${PVA_AUTO_FETCH_BOM_WATCH_DIR:-/mnt/pmc_rd}"
  export PVA_AUTO_FETCH_BOM_PLAIN_DIR="${PVA_AUTO_FETCH_BOM_PLAIN_DIR:-$DEPLOY_DIR/autofetch-inbox}"
  export PVA_SCRIPTS_DIR="$DEPLOY_DIR/scripts"
  mkdir -p "$PVA_AUTO_FETCH_BOM_PLAIN_DIR" "$PVA_SCRIPTS_DIR"
fi
cd "$DEPLOY_DIR"
nohup java $PVA_JAVA_OPTS -jar "$JAR_PATH" --spring.profiles.active="$SPRING_PROFILE" >"$LOG_FILE" 2>&1 &
started_pid=$!
echo "$started_pid" >"$PID_FILE"

deadline=$(( $(date +%s) + 120 ))
health_ok=0
while [[ $(date +%s) -lt $deadline ]]; do
  if curl -sf "http://127.0.0.1:${PVA_PORT}/pva-api/health" >/dev/null 2>&1; then
    health_ok=1
    break
  fi
  if ! kill -0 "$started_pid" 2>/dev/null; then
    log "ERROR: java process $started_pid exited before health OK"
    break
  fi
  sleep 2
done

listener_pid="$(port_listener_pids "$PVA_PORT" | head -1)"

echo "===PID==="
cat "$PID_FILE" 2>/dev/null || true
echo "===LISTENER==="
echo "${listener_pid:-none}"
echo "===PORT==="
ss -ltnp 2>/dev/null | grep ":${PVA_PORT}" || true
echo "===HTTP_HEALTH==="
if [[ "$health_ok" -eq 1 ]]; then
  echo "200"
  curl -sS "http://127.0.0.1:${PVA_PORT}/pva-api/health" || true
else
  echo "000"
fi
echo "===HTTP_INVENTORY_EDIT==="
inv_code="$(curl -s -o /dev/null -w '%{http_code}' "http://127.0.0.1:${PVA_PORT}/pva-api/inventory-edit?versionNo=202609" || echo 000)"
echo "$inv_code"
echo "===HTTP_EXPORT==="
export_tmp="$(mktemp /tmp/pva-inv-export.XXXXXX.xlsm)"
export_code="$(curl -s --max-time 120 -o "$export_tmp" -w '%{http_code}' "http://127.0.0.1:${PVA_PORT}/pva-api/inventory-edit/export?versionNo=202609" || echo 000)"
echo "$export_code"
if [[ "$export_code" == "200" && -f "$export_tmp" ]]; then
  export_size="$(wc -c <"$export_tmp" | tr -d ' ')"
  echo "export_bytes=${export_size:-0}"
fi
rm -f "$export_tmp" 2>/dev/null || true
echo "===LOG==="
tail -n 80 "$LOG_FILE" 2>/dev/null || true

if [[ "$health_ok" -ne 1 ]]; then
  log "ERROR: health check failed"
  exit 1
fi

if [[ -z "$listener_pid" || "$listener_pid" != "$started_pid" ]]; then
  log "ERROR: port :${PVA_PORT} listener pid=${listener_pid:-?} != started pid=$started_pid"
  exit 1
fi

# 业务接口可能需登录：200=可匿名/探针通过，401=鉴权生效也算进程就绪；5xx/000 才失败
accept_alive() {
  case "$1" in
    200|401) return 0 ;;
    *) return 1 ;;
  esac
}

if ! accept_alive "$inv_code"; then
  log "ERROR: /inventory-edit returned HTTP $inv_code (jar may be old or startup incomplete)"
  exit 1
fi

if ! accept_alive "$export_code"; then
  log "ERROR: /inventory-edit/export returned HTTP $export_code"
  exit 1
fi

if [[ "$inv_code" == "401" || "$export_code" == "401" ]]; then
  log "WARN: inventory-edit needs login (HTTP 401) — service is up; skip anonymous export probe"
fi

log "OK pva-service on :${PVA_PORT} pid=$started_pid"
