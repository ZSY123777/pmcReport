#!/usr/bin/env bash
# Ubuntu ç«¯ï¼è§£ååç«¯ãéå?jarãéå?desktop-agent
set -euo pipefail

# Caller (ubuntu-run) may pass DEPLOY_DIR / AGENT_DIR â?those must win over deploy.config
CALLER_DEPLOY_DIR="${DEPLOY_DIR:-}"
CALLER_AGENT_DIR="${AGENT_DIR:-}"

DEPLOY_DIR="${DEPLOY_DIR:-/home/l/local/budget}"
AGENT_DIR="${AGENT_DIR:-/home/l/local/desktop-agent}"
CONFIG_FILE="${CONFIG_FILE:-$DEPLOY_DIR/deploy.config}"

log() { echo "[deploy] $*"; }

strip_cr() {
  printf '%s' "${1//$'\r'/}"
}

load_config() {
  if [[ ! -f "$CONFIG_FILE" ]]; then
    log "warn: æªæ¾å?$CONFIG_FILEï¼ä½¿ç¨ç¯å¢åéé»è®¤å?
    return 0
  fi
  while IFS= read -r line || [[ -n "$line" ]]; do
    line="$(strip_cr "$line")"
    line="${line%%#*}"
    line="${line#"${line%%[![:space:]]*}"}"
    line="${line%"${line##*[![:space:]]}"}"
    [[ -z "$line" || "$line" != *=* ]] && continue
    key="$(strip_cr "${line%%=*}")"
    val="$(strip_cr "${line#*=}")"
    key="${key%"${key##*[![:space:]]}"}"
    key="${key#"${key%%[![:space:]]*}"}"
    val="${val#"${val%%[![:space:]]*}"}"
    val="${val%"${val##*[![:space:]]}"}"
    case "$key" in
      REMOTE_DIR|REMOTE_AGENT_DIR|SPRING_PROFILE|JAVA_OPTS|BACKEND_JAR_NAME|POI_SERVICE_PORT|PVA_JAR_NAME|PVA_SERVICE_PORT|PVA_JAVA_OPTS|IPORTAL_PASSWORD|FILEVAULT_PASSWORD|ICORD_USERNAME)
        export "$key=$val"
        ;;
    esac
  done < "$CONFIG_FILE"
}

load_config

if [[ -n "$CALLER_DEPLOY_DIR" ]]; then
  DEPLOY_DIR="$(strip_cr "$CALLER_DEPLOY_DIR")"
elif [[ -n "${REMOTE_DIR:-}" ]]; then
  DEPLOY_DIR="$(strip_cr "$REMOTE_DIR")"
else
  DEPLOY_DIR="/home/l/local/budget"
fi

if [[ -n "$CALLER_AGENT_DIR" ]]; then
  AGENT_DIR="$(strip_cr "$CALLER_AGENT_DIR")"
elif [[ -n "${REMOTE_AGENT_DIR:-}" ]]; then
  AGENT_DIR="$(strip_cr "$REMOTE_AGENT_DIR")"
else
  AGENT_DIR="/home/l/local/desktop-agent"
fi

JAR_NAME="$(strip_cr "${BACKEND_JAR_NAME:-poi-service.jar}")"
JAR_PATH="$DEPLOY_DIR/jar/$JAR_NAME"
SPRING_PROFILE="$(strip_cr "${SPRING_PROFILE:-prod}")"
JAVA_OPTS="$(strip_cr "${JAVA_OPTS:--Xms8g -Xmx24g -XX:+UseG1GC -XX:MaxGCPauseMillis=200}")"
PVA_JAR_NAME="$(strip_cr "${PVA_JAR_NAME:-pva-service.jar}")"
PVA_JAR_PATH="$DEPLOY_DIR/jar/$PVA_JAR_NAME"
PVA_NEW_JAR_PATH="${PVA_JAR_NEW_PATH:-$DEPLOY_DIR/jar/${PVA_JAR_NAME}.new}"
PVA_PORT="$(strip_cr "${PVA_SERVICE_PORT:-8082}")"
PVA_JAVA_OPTS="$(strip_cr "${PVA_JAVA_OPTS:--Xms256m -Xmx2g}")"

log "DEPLOY_DIR=$DEPLOY_DIR"
log "AGENT_DIR=$AGENT_DIR"

# ---------- rollback helpers ----------
TS="$(date +%Y%m%d%H%M%S)"
BACKUP_DIR="$DEPLOY_DIR/.rollback"
mkdir -p "$BACKUP_DIR"

BACKEND_PORT="${POI_SERVICE_PORT:-8081}"
DIST_PATH="$DEPLOY_DIR/dist"
DIST_BAK_PATH="$BACKUP_DIR/dist.bak.$TS"
DIST_NEW_PATH="$BACKUP_DIR/dist.new.$TS"

JAR_NAME="$(strip_cr "${BACKEND_JAR_NAME:-poi-service.jar}")"
JAR_PATH="$DEPLOY_DIR/jar/$JAR_NAME"
NEW_JAR_PATH="${BACKEND_JAR_NEW_PATH:-$JAR_PATH}"
JAR_BAK_PATH="$BACKUP_DIR/$JAR_NAME.bak.$TS"
JAR_FAILED_PATH="$BACKUP_DIR/$JAR_NAME.failed.$TS"

rollback_happened=0

log_step() { log "$*"; }

stop_backend() {
  if [[ -f "$DEPLOY_DIR/poi-service.pid" ]]; then
    old_pid="$(cat "$DEPLOY_DIR/poi-service.pid" 2>/dev/null || true)"
    [[ -n "$old_pid" ]] && kill "$old_pid" 2>/dev/null || true
    rm -f "$DEPLOY_DIR/poi-service.pid" 2>/dev/null || true
  fi
  pkill -f "$JAR_NAME" 2>/dev/null || true
  sleep 1
}

start_backend() {
  local jar_file="$1"
  mkdir -p "$DEPLOY_DIR/logs"
  nohup java $JAVA_OPTS -jar "$jar_file" --spring.profiles.active="$SPRING_PROFILE" \
    >"$DEPLOY_DIR/logs/poi-service.log" 2>&1 &
  echo $! >"$DEPLOY_DIR/poi-service.pid"
  log "åç«¯ pid=$(cat "$DEPLOY_DIR/poi-service.pid")"
}

stop_pva() {
  if [[ -f "$DEPLOY_DIR/pva-service.pid" ]]; then
    old_pid="$(cat "$DEPLOY_DIR/pva-service.pid" 2>/dev/null || true)"
    [[ -n "$old_pid" ]] && kill "$old_pid" 2>/dev/null || true
    rm -f "$DEPLOY_DIR/pva-service.pid" 2>/dev/null || true
  fi
  pkill -f "$PVA_JAR_NAME" 2>/dev/null || true
  sleep 1
}

start_pva() {
  local jar_file="$1"
  mkdir -p "$DEPLOY_DIR/logs"
  nohup java $PVA_JAVA_OPTS -jar "$jar_file" --spring.profiles.active="$SPRING_PROFILE" \
    >"$DEPLOY_DIR/logs/pva-service.log" 2>&1 &
  echo $! >"$DEPLOY_DIR/pva-service.pid"
  log "PVA pid=$(cat "$DEPLOY_DIR/pva-service.pid")"
}

wait_pva_health() {
  local deadline=$(( $(date +%s) + 120 ))
  local u="http://127.0.0.1:${PVA_PORT}/pva-api/health"
  while [[ $(date +%s) -lt $deadline ]]; do
    if curl -sf "$u" >/dev/null 2>&1; then
      log "PVA å¥åº·æ£æ¥ OK: $u"
      return 0
    fi
    sleep 2
  done
  return 1
}

apply_nginx_pva() {
  local conf="$DEPLOY_DIR/nginx-ubuntu.conf"
  if [[ ! -f "$conf" ]]; then
    log "warn: æªæ¾å° $confï¼è·³è¿ nginx æ´æ°"
    return 0
  fi
  if ! sudo -n true >/dev/null 2>&1; then
    log "warn: æ åå¯ sudoï¼è¯·æå¨æ $conf è£å° /etc/nginx/sites-enabled/default å¹¶ nginx -s reload"
    return 0
  fi
  if sudo nginx -t >/dev/null 2>&1; then
    sudo cp -f "$conf" /etc/nginx/sites-enabled/default
    if sudo nginx -t; then
      sudo nginx -s reload
      log "nginx å·²æ´æ°å¹¶ reloadï¼å« /pva-api -> :8082ï¼"
    else
      log "ERROR: nginx -t å¤±è´¥ï¼æª reload"
      return 1
    fi
  else
    sudo cp -f "$conf" /etc/nginx/sites-enabled/default
    if sudo nginx -t && sudo nginx -s reload; then
      log "nginx å·²æ´æ°å¹¶ reloadï¼å« /pva-api -> :8082ï¼"
    else
      log "ERROR: åå¥ nginx åæ ¡éªå¤±è´¥"
      return 1
    fi
  fi
}

backend_health_urls=(
  "http://127.0.0.1:${BACKEND_PORT}/poi-api/test/health"
  "http://127.0.0.1:${BACKEND_PORT}/poi-api/health"
  "http://127.0.0.1:${BACKEND_PORT}/api/test/health"
  "http://127.0.0.1:${BACKEND_PORT}/health"
)

wait_backend_health() {
  local deadline=$(( $(date +%s) + 120 ))
  while [[ $(date +%s) -lt $deadline ]]; do
    for u in "${backend_health_urls[@]}"; do
      if curl -sf "$u" >/dev/null 2>&1; then
        log "åç«¯å¥åº·æ£æ?OK: $u"
        return 0
      fi
    done
    sleep 2
  done
  return 1
}

frontend_check() {
  # nginx: root=$DEPLOY_DIR/dist, å¤é¡µåºç¨: dist/<app>/index.html
  if [[ ! -f "$DIST_PATH/main/index.html" ]]; then
    return 1
  fi
  curl -sf "http://127.0.0.1/main/" >/dev/null 2>&1
}

restore_backend_from_backup() {
  if [[ -f "$JAR_BAK_PATH" ]]; then
    stop_backend
    if [[ -f "$JAR_PATH" ]]; then
      mv -f "$JAR_PATH" "$JAR_FAILED_PATH" 2>/dev/null || true
    fi
    cp -f "$JAR_BAK_PATH" "$JAR_PATH"
    start_backend "$JAR_PATH"
    wait_backend_health || return 1
    return 0
  fi
  log "ERROR: æ¾ä¸å°æ§ jar å¤ä»½ï¼æ æ³åæ»åç«¯ï¼$JAR_BAK_PATH ä¸å­å¨ï¼"
  return 1
}

restore_frontend_from_backup_if_needed() {
  if [[ -d "$DIST_BAK_PATH" ]]; then
    rm -rf "$DIST_PATH" 2>/dev/null || true
    mv "$DIST_BAK_PATH" "$DIST_PATH"
  fi
}

# ---------- 1. åç«¯ï¼åè§£åå?tempï¼æ ¡éªéè¿ååæäº¤ï¼?----------
if [[ ! -f "$DEPLOY_DIR/dist.zip" ]]; then
  log "ERROR: æªæ¾å?$DEPLOY_DIR/dist.zipï¼åç«¯æªæ´æ°ï¼?
  exit 1
fi

rm -rf "$DIST_NEW_PATH"
mkdir -p "$DIST_NEW_PATH"

log "è§£ååç«¯ dist.zip -> temp: $DIST_NEW_PATH"
# Python è§£åï¼å¼å®?Windows zip åææ è·¯å¾?python3 - "$DEPLOY_DIR/dist.zip" "$DIST_NEW_PATH" <<'PY'
import sys, zipfile
from pathlib import Path
src, dst = Path(sys.argv[1]), Path(sys.argv[2])
with zipfile.ZipFile(src) as zf:
    for info in zf.infolist():
        name = info.filename.replace("\\", "/").lstrip("/")
        if not name or name.endswith("/"):
            continue
        target = dst / name
        target.parent.mkdir(parents=True, exist_ok=True)
        with zf.open(info) as src_f, open(target, "wb") as out_f:
            out_f.write(src_f.read())
print("ok", dst)
PY
if [[ ! -f "$DIST_NEW_PATH/main/index.html" ]]; then
  log "ERROR: è§£ååç¼ºå°?$DIST_NEW_PATH/main/index.html"
  exit 1
fi
log "åç«¯æ°çæ¬å·²è§£åå®æ: $DIST_NEW_PATH/main/index.html"

# ---------- 2. åç«¯ï¼å¤ä»½æ§ jar -> å¯å¨æ?jar -> å¥åº·æ£æ¥ï¼å¤±è´¥ååæ»å¹¶éå¯æ?jarï¼?----------
if [[ ! -f "$NEW_JAR_PATH" ]]; then
  log "ERROR: æªæ¾å°æ°åç«¯ jar: $NEW_JAR_PATH"
  exit 1
fi

if [[ -f "$JAR_PATH" ]]; then
  cp -f "$JAR_PATH" "$JAR_BAK_PATH"
  log "å·²å¤ä»½æ§åç«¯ jar: $JAR_BAK_PATH"
else
  log "warn: æªæ¾å°æ§åç«¯ jarï¼?JAR_PATHï¼ï¼åæ»è½ååé"
fi

stop_backend
stop_pva

# åªæå¨æ° jar ä½äº .new æ¶æ mvï¼å¼å®¹æ§ä¸ä¼ æ¹å¼ï¼NEW_JAR_PATH == JAR_PATHï¼?if [[ "$NEW_JAR_PATH" != "$JAR_PATH" ]]; then
  mv -f "$NEW_JAR_PATH" "$JAR_PATH"
fi

start_backend "$JAR_PATH"

if ! wait_backend_health; then
  log "ERROR: æ°åç«¯å¯å¨å¤±è´¥ï¼åå¤åæ»æ§åç«¯å¹¶éå¯..."
  if restore_backend_from_backup; then
    rollback_happened=1
    log "åç«¯å·²åæ»å°æ§çæ¬å¹¶æ¢å¤å¥åº·ãåç«¯ä»ä¿ææ?distï¼æªæäº¤æ°çæ¬ï¼ã?
  else
    log "ERROR: åæ»åç«¯ä»å¤±è´¥ï¼å·²ç ´å?æ æ³æ¢å¤ï¼ã?
    exit 1
  fi
else
  log "åç«¯æ°çæ¬å¥åº· OK"

  if [[ -f "$PVA_NEW_JAR_PATH" || -f "$PVA_JAR_PATH" ]]; then
    if [[ -f "$PVA_NEW_JAR_PATH" && "$PVA_NEW_JAR_PATH" != "$PVA_JAR_PATH" ]]; then
      mv -f "$PVA_NEW_JAR_PATH" "$PVA_JAR_PATH"
    fi
    start_pva "$PVA_JAR_PATH"
    if ! wait_pva_health; then
      log "ERROR: pva-service :${PVA_PORT} å¯å¨å¤±è´¥ï¼è§ $DEPLOY_DIR/logs/pva-service.log"
      tail -n 40 "$DEPLOY_DIR/logs/pva-service.log" 2>/dev/null || true
      exit 1
    fi
  else
    log "warn: æªæ¾å° pva-service jarï¼è·³è¿ 8082"
  fi

  apply_nginx_pva || true

  log "æäº¤åç«¯ dist æ°çæ¬..."

  # ---------- 3. æäº¤åç«¯ distï¼å¤±è´¥ååæ»ååç«¯ï¼ ----------
  if [[ -d "$DIST_BAK_PATH" ]]; then rm -rf "$DIST_BAK_PATH"; fi
  if [[ -d "$DIST_PATH" ]]; then
    mv "$DIST_PATH" "$DIST_BAK_PATH"
  fi
  mv "$DIST_NEW_PATH" "$DIST_PATH"

  if ! frontend_check; then
    log "ERROR: åç«¯æäº¤åæ ¡éªå¤±è´¥ï¼åæ»ååç«¯å°æ§çæ¬å¹¶éå¯..."
    rollback_happened=1
    restore_frontend_from_backup_if_needed
    restore_backend_from_backup || exit 1
  else
    log "åç«¯æäº¤å¹¶æ ¡éª?OK: http://127.0.0.1/main/"
  fi
fi

# ---------- 3. agent å­è¯ ----------
mkdir -p "$AGENT_DIR/data"
if [[ -f "$AGENT_DIR/data/secrets.env" ]]; then
  log "agent secrets.env å·²å°±ç»?
elif [[ -f "$DEPLOY_DIR/deploy.config" ]]; then
  log "ä»?deploy.config çæ secrets.env ..."
  tr -d '\r' < "$DEPLOY_DIR/deploy.config" \
    | grep -E '^(IPORTAL_PASSWORD|FILEVAULT_PASSWORD|ICORD_USERNAME)=' \
    >"$AGENT_DIR/data/secrets.env" 2>/dev/null || true
fi

verify_deploy_version() {
  local manifest="$DEPLOY_DIR/deploy.version.json"
  if [[ ! -f "$manifest" ]]; then
    log "warn: æªæ¾å?deploy.version.jsonï¼è·³è¿çæ¬æ ¡éª?
    return 0
  fi
  local ver
  ver="$(python3 - "$manifest" <<'PY'
import json, sys
with open(sys.argv[1], encoding='utf-8') as f:
    data = json.load(f)
print(data.get('version', ''))
PY
)"
  if [[ -n "$ver" ]]; then
    printf '%s\n' "$ver" >"$DEPLOY_DIR/active-version.txt"
    log "å½åçæ¬: $ver"
  fi
  if ! python3 - "$DEPLOY_DIR" "$AGENT_DIR" "$JAR_PATH" "$manifest" <<'PY'
import json, sys
from pathlib import Path
deploy_dir, agent_dir, jar_path, manifest_path = sys.argv[1:5]
with open(manifest_path, encoding='utf-8') as f:
    manifest = json.load(f)
components = manifest.get('components') or {}

def sha256(path: Path) -> str:
    import hashlib
    h = hashlib.sha256()
    with open(path, 'rb') as f:
        for chunk in iter(lambda: f.read(1024 * 1024), b''):
            h.update(chunk)
    return h.hexdigest()

failed = False
backend = components.get('backend') or {}
expected = backend.get('sha256')
if expected and Path(jar_path).is_file():
    got = sha256(Path(jar_path))
    ok = got == expected
    print(f"[version] {'OK' if ok else 'MISMATCH'} backend jar: got={got} expected={expected}")
    failed = failed or not ok

agent_marker = Path(agent_dir) / 'DEPLOY_VERSION.json'
if agent_marker.is_file():
    with open(agent_marker, encoding='utf-8') as f:
        agent_ver = json.load(f)
    print(f"[version] OK agent DEPLOY_VERSION: {agent_ver.get('version', '')}")
else:
    print(f"[version] warn agent DEPLOY_VERSION.json missing (manifest={manifest.get('version', '')})")

if failed:
    raise SystemExit(2)
PY
  then
    log "ERROR: çæ¬æ ¡éªå¤±è´¥ï¼æä»¶å¯è½æªæ­£ç¡®è¦çï¼?
    exit 1
  fi
  log "çæ¬æ ¡éªéè¿"
}

# ---------- 4. desktop-agent ----------
restart_agent() {
  if [[ ! -f "$AGENT_DIR/run.py" ]]; then
    log "ERROR: æªæ¾å?$AGENT_DIR/run.pyï¼agent æªæ­£ç¡®è§£åå° Ubuntuï¼?
    ls -la "$AGENT_DIR" 2>/dev/null || true
    exit 1
  fi
  if [[ ! -f "$AGENT_DIR/scripts/ubuntu/start.sh" ]]; then
    log "ERROR: æªæ¾å?$AGENT_DIR/scripts/ubuntu/start.sh"
    exit 1
  fi

  cd "$AGENT_DIR"
  log "éå¯ desktop-agent (Ubuntu) ..."
  # å»æ Windows CRLFï¼é¿å?set: pipefail æ æéé¡¹
  find "$AGENT_DIR" -type f -name '*.sh' -print0 2>/dev/null | xargs -0 -r sed -i 's/\r$//' || true
  if [[ -f "$AGENT_DIR/.env" ]]; then
    sed -i 's/\r$//' "$AGENT_DIR/.env" || true
  fi

  python3 "$AGENT_DIR/run.py" stop || true
  # start.sh é¦æ¬¡ä¼è£ venv / playwrightï¼å¯è½è¾ä¹?  if ! bash "$AGENT_DIR/scripts/ubuntu/start.sh"; then
    log "ERROR: start.sh å¤±è´¥"
    tail -n 80 "$AGENT_DIR/data/agent.log" 2>/dev/null || true
    tail -n 80 "$AGENT_DIR/data/executor.log" 2>/dev/null || true
    exit 1
  fi

  sleep 2
  if curl -sf "http://127.0.0.1:18081/health" >/dev/null; then
    log "Agent :18081 OK"
  else
    log "ERROR: Agent :18081 æªååºï¼æ¥å¿è§ä¸ï¼?
    tail -n 80 "$AGENT_DIR/data/agent.log" 2>/dev/null || true
    exit 1
  fi
  if curl -sf "http://127.0.0.1:18080/health" >/dev/null; then
    log "Executor :18080 OK"
  else
    log "ERROR: Executor :18080 æªååºï¼æ¥å¿è§ä¸ï¼?
    tail -n 80 "$AGENT_DIR/data/executor.log" 2>/dev/null || true
    exit 1
  fi
}

restart_agent
verify_deploy_version
if [[ "$rollback_happened" -eq 1 ]]; then
  log "é¨ç½²å®æï¼å·²åæ»å°ä¸ä¸ä¸ªååç«¯çæ¬ï¼?
else
  if [[ -f "$DEPLOY_DIR/scripts/deploy-control.sh" ]]; then
    bash "$DEPLOY_DIR/scripts/deploy-control.sh" mark-success || true
  else
    ver="$(cat "$DEPLOY_DIR/active-version.txt" 2>/dev/null || true)"
    if [[ -n "$ver" ]]; then
      printf '%s\n' "$ver" >"$DEPLOY_DIR/last-success-version.txt"
      log "å·²æ è®°ä¸æ¬¡æåçæ? $ver"
    fi
  fi
  log "é¨ç½²å®æ"
fi
