#!/usr/bin/env bash
# uploaded by restart-poi-prod.ps1
set -euo pipefail

DEPLOY_DIR="${DEPLOY_DIR:-/home/l/local/budget}"
CONFIG_FILE="${CONFIG_FILE:-$DEPLOY_DIR/deploy.config}"
POI_JAR_NAME="${BACKEND_JAR_NAME:-poi-service.jar}"
POI_JAVA_OPTS="${JAVA_OPTS:--Xms8g -Xmx24g -XX:+UseG1GC -XX:MaxGCPauseMillis=200 -Duser.timezone=Asia/Shanghai}"
SPRING_PROFILE="${SPRING_PROFILE:-prod}"
POI_PORT="${POI_SERVICE_PORT:-8081}"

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
      REMOTE_DIR|SPRING_PROFILE|BACKEND_JAR_NAME|POI_SERVICE_PORT|JAVA_OPTS)
        export "$key=$val"
        ;;
    esac
  done < "$CONFIG_FILE"
fi

DEPLOY_DIR="$(strip_cr "${REMOTE_DIR:-$DEPLOY_DIR}")"
JAR_PATH="$DEPLOY_DIR/jar/$(strip_cr "${BACKEND_JAR_NAME:-poi-service.jar}")"
LOG_FILE="$DEPLOY_DIR/logs/poi-service.log"
PID_FILE="$DEPLOY_DIR/poi-service.pid"
POI_JAVA_OPTS="$(strip_cr "${JAVA_OPTS:--Xms8g -Xmx24g -XX:+UseG1GC -XX:MaxGCPauseMillis=200 -Duser.timezone=Asia/Shanghai}")"
# 配置里自定义 JAVA_OPTS 时也强制北京时区
if [[ " ${POI_JAVA_OPTS} " != *" -Duser.timezone="* ]]; then
  POI_JAVA_OPTS="${POI_JAVA_OPTS} -Duser.timezone=Asia/Shanghai"
fi
SPRING_PROFILE="$(strip_cr "${SPRING_PROFILE:-prod}")"
POI_PORT="$(strip_cr "${POI_SERVICE_PORT:-8081}")"

log() { echo "[restart-poi] $*"; }

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
LOCK_LIB="$SCRIPT_DIR/lib-deploy-lock.sh"
if [[ -f "$LOCK_LIB" ]]; then
  # shellcheck source=lib-deploy-lock.sh
  source "$LOCK_LIB"
  if deploy_lock_is_active && [[ "${DEPLOY_MAINTENANCE_OK:-}" != "1" ]]; then
    log "ERROR: deploy/maintenance lock present, refuse poi restart ($(deploy_lock_summary))"
    exit 1
  fi
fi

port_listener_pids() {
  local port="$1"
  ss -ltnp 2>/dev/null | grep ":${port} " | sed -n 's/.*pid=\([0-9][0-9]*\).*/\1/p' | sort -u
}

stop_poi_processes() {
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

  pkill -f "[p]oi-service\.jar" 2>/dev/null || true
  pkill -f "[p]oi-service.jar" 2>/dev/null || true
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

log "stop old poi on :${POI_PORT} ..."
stop_poi_processes "$POI_PORT"
wait_port_free "$POI_PORT"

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
  log "warn: missing local-app-secrets.env (POI_DB_PASSWORD empty -> login fail)"
fi
log "DB env lens: POI_DB_PASSWORD=${#POI_DB_PASSWORD} PVA_DB_PASSWORD=${#PVA_DB_PASSWORD} MTR_DB_PASSWORD=${#MTR_DB_PASSWORD} POI_DB_USER=${POI_DB_USER:-}"
if [[ -z "${POI_DB_PASSWORD:-}" ]]; then
  log "ERROR: POI_DB_PASSWORD empty after secrets load — refuse to start"
  exit 1
fi
# 必须在 deploy-dir 下启动，保证 ./data 与 {deploy-dir}/data 一致（部署私信配置）
cd "$DEPLOY_DIR"
nohup java $POI_JAVA_OPTS -jar "$JAR_PATH" --spring.profiles.active="$SPRING_PROFILE" >"$LOG_FILE" 2>&1 &
started_pid=$!
echo "$started_pid" >"$PID_FILE"

deadline=$(( $(date +%s) + 180 ))
health_ok=0
while [[ $(date +%s) -lt $deadline ]]; do
  if curl -sf "http://127.0.0.1:${POI_PORT}/poi-api/test/health" >/dev/null 2>&1; then
    health_ok=1
    break
  fi
  if ! kill -0 "$started_pid" 2>/dev/null; then
    log "ERROR: java process $started_pid exited before health OK"
    break
  fi
  sleep 2
done

listener_pid="$(port_listener_pids "$POI_PORT" | head -1)"

echo "===PID==="
cat "$PID_FILE" 2>/dev/null || true
echo "===LISTENER==="
echo "${listener_pid:-none}"
echo "===PORT==="
ss -ltnp 2>/dev/null | grep ":${POI_PORT}" || true
echo "===HTTP_HEALTH==="
if [[ "$health_ok" -eq 1 ]]; then
  echo "200"
  curl -sS "http://127.0.0.1:${POI_PORT}/poi-api/test/health" || true
else
  echo "000"
fi
echo "===HTTP_USERNAMES==="
user_code="$(curl -s -o /dev/null -w '%{http_code}' "http://127.0.0.1:${POI_PORT}/poi-api/file-vault/auth/usernames" || echo 000)"
echo "$user_code"
echo "===LOG==="
tail -n 80 "$LOG_FILE" 2>/dev/null || true

if [[ "$health_ok" -ne 1 ]]; then
  log "ERROR: health check failed"
  exit 1
fi

if [[ -z "$listener_pid" || "$listener_pid" != "$started_pid" ]]; then
  log "ERROR: port :${POI_PORT} listener pid=${listener_pid:-?} != started pid=$started_pid"
  exit 1
fi

if [[ "$user_code" != "200" ]]; then
  log "ERROR: /file-vault/auth/usernames returned HTTP $user_code"
  exit 1
fi

log "OK poi-service on :${POI_PORT} pid=$started_pid"
