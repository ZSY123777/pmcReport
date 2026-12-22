#!/usr/bin/env bash
# Ubuntu deploy: unpack frontend, swap jar；默认不更新/重启 desktop-agent（全量 ubuntu-run 已剔除 agent）
# 需要更 agent 时用 ubuntu-agent-run / ubuntu-remote-agent-start.sh
set -euo pipefail

# Caller (ubuntu-run) may pass DEPLOY_DIR / AGENT_DIR; those must win over deploy.config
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
    log "warn: missing $CONFIG_FILE, using env defaults"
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
      REMOTE_DIR|REMOTE_AGENT_DIR|SPRING_PROFILE|JAVA_OPTS|BACKEND_JAR_NAME|POI_SERVICE_PORT|PVA_JAR_NAME|PVA_SERVICE_PORT|PVA_JAVA_OPTS|SKIP_PVA_SERVICE|IPORTAL_PASSWORD|FILEVAULT_PASSWORD|ICORD_USERNAME|PVA_AUTO_FETCH_BOM_WATCH_DIR|PVA_AUTO_FETCH_BOM_PLAIN_DIR|PVA_BOM_DECRYPT_URL|PVA_BOM_HELPER_TOKEN)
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
JAVA_OPTS="$(strip_cr "${JAVA_OPTS:--Xms8g -Xmx24g -XX:+UseG1GC -XX:MaxGCPauseMillis=200 -Duser.timezone=Asia/Shanghai}")"
if [[ " ${JAVA_OPTS} " != *" -Duser.timezone="* ]]; then
  JAVA_OPTS="${JAVA_OPTS} -Duser.timezone=Asia/Shanghai"
fi
PVA_JAR_NAME="$(strip_cr "${PVA_JAR_NAME:-pva-service.jar}")"
PVA_JAR_PATH="$DEPLOY_DIR/jar/$PVA_JAR_NAME"
PVA_NEW_JAR_PATH="${PVA_JAR_NEW_PATH:-$DEPLOY_DIR/jar/${PVA_JAR_NAME}.new}"
PVA_PORT="$(strip_cr "${PVA_SERVICE_PORT:-8082}")"
PVA_JAVA_OPTS="$(strip_cr "${PVA_JAVA_OPTS:--Xms256m -Xmx2g -Duser.timezone=Asia/Shanghai}")"
if [[ " ${PVA_JAVA_OPTS} " != *" -Duser.timezone="* ]]; then
  PVA_JAVA_OPTS="${PVA_JAVA_OPTS} -Duser.timezone=Asia/Shanghai"
fi
SKIP_PVA_SERVICE="$(strip_cr "${SKIP_PVA_SERVICE:-0}")"

# 默认跳过 agent；显式 SKIP_AGENT_DEPLOY=0 才重启（全量 ubuntu-run 会传 1）
SKIP_AGENT_DEPLOY="$(strip_cr "${SKIP_AGENT_DEPLOY:-1}")"

log "DEPLOY_DIR=$DEPLOY_DIR"
log "AGENT_DIR=$AGENT_DIR"
log "SKIP_PVA_SERVICE=$SKIP_PVA_SERVICE"
log "SKIP_AGENT_DEPLOY=$SKIP_AGENT_DEPLOY"

DEPLOY_SCRIPT_DIR="$DEPLOY_DIR/scripts"
LOCK_LIB="$DEPLOY_SCRIPT_DIR/lib-deploy-lock.sh"
if [[ -f "$LOCK_LIB" ]]; then
  # shellcheck source=lib-deploy-lock.sh
  source "$LOCK_LIB"
  if ! deploy_lock_acquire "ubuntu-remote-deploy.sh"; then
    log "ERROR: another deploy/restart is in progress ($(deploy_lock_summary))"
    exit 1
  fi
  trap deploy_lock_release EXIT
fi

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

load_runtime_secrets() {
  local script_dir="$DEPLOY_DIR/scripts"
  if [[ -f "$script_dir/lib-app-secrets-env.sh" ]]; then
    # shellcheck source=lib-app-secrets-env.sh
    source "$script_dir/lib-app-secrets-env.sh"
    if ! load_app_secrets_env "$DEPLOY_DIR"; then
      log "warn: missing local-app-secrets.env (ProjmtrUser password empty -> pva/poi DB login fail)"
    fi
    if [[ "${POI_DB_USER:-}" == "SA" ]] || [[ "${POI_DB_URL:-}" == *BudgetDB* ]]; then
      log "ERROR: local-app-secrets.env looks like Win 本地库 (SA/BudgetDB). Upload prod-app-secrets.env instead."
      return 1
    fi
    return 0
  fi
  log "warn: missing lib-app-secrets-env.sh / local-app-secrets.env"
  return 1
}

start_backend() {
  local jar_file="$1"
  mkdir -p "$DEPLOY_DIR/logs"
  load_runtime_secrets || { log "ERROR: refuse to start poi without valid prod secrets"; return 1; }
  cd "$DEPLOY_DIR"
  # shellcheck disable=SC2086
  nohup java $JAVA_OPTS -jar "$jar_file" --spring.profiles.active="$SPRING_PROFILE" \
    >"$DEPLOY_DIR/logs/poi-service.log" 2>&1 &
  echo $! >"$DEPLOY_DIR/poi-service.pid"
  log "backend pid=$(cat "$DEPLOY_DIR/poi-service.pid")"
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
  local script_dir="$DEPLOY_DIR/scripts"
  mkdir -p "$DEPLOY_DIR/logs" "$script_dir"
  load_runtime_secrets || { log "ERROR: refuse to start pva without valid prod secrets"; return 1; }
  if [[ -f "$script_dir/lib-pva-autofetch-env.sh" ]]; then
    # shellcheck source=lib-pva-autofetch-env.sh
    source "$script_dir/lib-pva-autofetch-env.sh"
    load_pva_autofetch_config_vars "$CONFIG_FILE"
    apply_pva_autofetch_env "$DEPLOY_DIR"
    log_pva_autofetch_env "deploy"
  else
    export PVA_AUTO_FETCH_BOM_WATCH_DIR="${PVA_AUTO_FETCH_BOM_WATCH_DIR:-/mnt/pmc_rd}"
    export PVA_AUTO_FETCH_BOM_PLAIN_DIR="${PVA_AUTO_FETCH_BOM_PLAIN_DIR:-$DEPLOY_DIR/autofetch-inbox}"
    export PVA_SCRIPTS_DIR="$script_dir"
    mkdir -p "$PVA_AUTO_FETCH_BOM_PLAIN_DIR"
  fi
  cd "$DEPLOY_DIR"
  # shellcheck disable=SC2086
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
      log "PVA health OK: $u"
      return 0
    fi
    sleep 2
  done
  return 1
}

skip_pva_now() {
  [[ "$SKIP_PVA_SERVICE" == "1" || "$SKIP_PVA_SERVICE" == "true" || "$SKIP_PVA_SERVICE" == "yes" ]]
}

pva_is_healthy() {
  curl -sf "http://127.0.0.1:${PVA_PORT}/pva-api/health" >/dev/null 2>&1
}

ensure_pva_running() {
  if pva_is_healthy; then
    log "pva-service already healthy on :${PVA_PORT}"
    return 0
  fi
  if [[ -f "$PVA_NEW_JAR_PATH" && "$PVA_NEW_JAR_PATH" != "$PVA_JAR_PATH" ]]; then
    if skip_pva_now; then
      log "SKIP_PVA_SERVICE=1: not swapping pva jar, start existing $PVA_JAR_PATH"
      rm -f "$PVA_NEW_JAR_PATH" 2>/dev/null || true
    else
      mv -f "$PVA_NEW_JAR_PATH" "$PVA_JAR_PATH"
    fi
  fi
  if [[ ! -f "$PVA_JAR_PATH" ]]; then
    log "ERROR: pva-service jar missing ($PVA_JAR_PATH); /pvaDashboard/ will 502"
    return 1
  fi
  log "start pva-service (was down; /pva-api needs :${PVA_PORT}) ..."
  start_pva "$PVA_JAR_PATH"
  if ! wait_pva_health; then
    log "ERROR: pva-service :${PVA_PORT} failed to start, see $DEPLOY_DIR/logs/pva-service.log"
    tail -n 40 "$DEPLOY_DIR/logs/pva-service.log" 2>/dev/null || true
    return 1
  fi
  return 0
}

apply_nginx_pva() {
  local conf="$DEPLOY_DIR/nginx-ubuntu.conf"
  if [[ ! -f "$conf" ]]; then
    log "warn: missing $conf, skip nginx update"
    return 0
  fi
  if ! sudo -n true >/dev/null 2>&1; then
    log "warn: no passwordless sudo; please install $conf to /etc/nginx/sites-enabled/default and nginx -s reload"
    return 0
  fi
  if sudo nginx -t >/dev/null 2>&1; then
    sudo cp -f "$conf" /etc/nginx/sites-enabled/default
    if sudo nginx -t; then
      sudo nginx -s reload
      log "nginx updated and reloaded (includes /pva-api -> :8082)"
    else
      log "ERROR: nginx -t failed, not reloaded"
      return 1
    fi
  else
    sudo cp -f "$conf" /etc/nginx/sites-enabled/default
    if sudo nginx -t && sudo nginx -s reload; then
      log "nginx updated and reloaded (includes /pva-api -> :8082)"
    else
      log "ERROR: nginx validation failed after write"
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
        log "backend health OK: $u"
        return 0
      fi
    done
    sleep 2
  done
  return 1
}

frontend_check() {
  # nginx: root=$DEPLOY_DIR/dist, multi-page apps: dist/<app>/index.html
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
  log "ERROR: old jar backup not found, cannot rollback backend ($JAR_BAK_PATH missing)"
  return 1
}

restore_frontend_from_backup_if_needed() {
  if [[ -d "$DIST_BAK_PATH" ]]; then
    rm -rf "$DIST_PATH" 2>/dev/null || true
    mv "$DIST_BAK_PATH" "$DIST_PATH"
  fi
}

# ---------- 1. frontend: unzip to temp, validate, then commit ----------
if [[ ! -f "$DEPLOY_DIR/dist.zip" ]]; then
  log "ERROR: missing $DEPLOY_DIR/dist.zip (frontend not uploaded)"
  exit 1
fi

rm -rf "$DIST_NEW_PATH"
mkdir -p "$DIST_NEW_PATH"

log "unzip frontend dist.zip -> temp: $DIST_NEW_PATH"
# Python unzip: normalize Windows backslash paths inside zip
python3 - "$DEPLOY_DIR/dist.zip" "$DIST_NEW_PATH" <<'PY'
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
  log "ERROR: after unzip missing $DIST_NEW_PATH/main/index.html"
  exit 1
fi
log "frontend unpacked OK: $DIST_NEW_PATH/main/index.html"

# ---------- 2. backend: backup old jar -> start new jar -> health; rollback on fail ----------
if [[ ! -f "$NEW_JAR_PATH" ]]; then
  log "ERROR: missing new backend jar: $NEW_JAR_PATH"
  exit 1
fi

new_jar_size="$(stat -c%s "$NEW_JAR_PATH" 2>/dev/null || echo 0)"
if [[ "${new_jar_size:-0}" -lt 20000000 ]]; then
  log "ERROR: new backend jar is ${new_jar_size} bytes (need spring-boot fat jar, typically 40MB+)"
  log "ERROR: refusing to swap live poi-service. Previous version stays running."
  exit 1
fi

if [[ -f "$JAR_PATH" ]]; then
  cp -f "$JAR_PATH" "$JAR_BAK_PATH"
  log "backed up old backend jar: $JAR_BAK_PATH"
else
  log "warn: old backend jar missing ($JAR_PATH), rollback ability limited"
fi

stop_backend
if skip_pva_now && pva_is_healthy; then
  log "SKIP_PVA_SERVICE=1: leave healthy pva-service running"
else
  stop_pva
fi

# only mv when new jar is a .new path; legacy upload may set NEW_JAR_PATH == JAR_PATH
if [[ "$NEW_JAR_PATH" != "$JAR_PATH" ]]; then
  mv -f "$NEW_JAR_PATH" "$JAR_PATH"
fi

start_backend "$JAR_PATH"

if ! wait_backend_health; then
  log "ERROR: new backend failed to start, rolling back old backend..."
  tail -n 80 "$DEPLOY_DIR/logs/poi-service.log" 2>/dev/null || true
  if restore_backend_from_backup; then
    rollback_happened=1
    log "backend rolled back and healthy. frontend kept on old dist (new not committed)."
  else
    log "ERROR: backend rollback still failed (broken / unrestorable)."
    exit 1
  fi
else
  log "backend new version healthy OK"

  apply_nginx_pva || true

  log "committing frontend dist..."

  # ---------- 3. commit frontend dist (on fail rollback both) ----------
  if [[ -d "$DIST_BAK_PATH" ]]; then rm -rf "$DIST_BAK_PATH"; fi
  if [[ -d "$DIST_PATH" ]]; then
    mv "$DIST_PATH" "$DIST_BAK_PATH"
  fi
  mv "$DIST_NEW_PATH" "$DIST_PATH"

  if ! frontend_check; then
    log "ERROR: frontend commit validation failed, rolling back frontend+backend..."
    rollback_happened=1
    restore_frontend_from_backup_if_needed
    restore_backend_from_backup || exit 1
  else
    log "frontend committed OK: http://127.0.0.1/main/"
  fi
fi

if ! ensure_pva_running; then
  log "ERROR: pva-service not up; PVA homepage /pvaDashboard/ will show empty (502 /pva-api)"
  exit 1
fi

# ---------- 3. agent credentials ----------
# 全量部署默认不碰 agent；仅在显式启用 agent 部署时才补 secrets
if [[ "$SKIP_AGENT_DEPLOY" == "1" || "$SKIP_AGENT_DEPLOY" == "true" || "$SKIP_AGENT_DEPLOY" == "yes" ]]; then
  log "SKIP_AGENT_DEPLOY=1: leave agent secrets/dir unchanged"
else
  # 已有 secrets.env 保留；仅缺失且 IPORTAL_PASSWORD 非空时才从 deploy.config 生成
  mkdir -p "$AGENT_DIR/data"
  if [[ -f "$AGENT_DIR/data/secrets.env" ]]; then
    log "agent secrets.env ready (keep existing)"
  elif [[ -f "$DEPLOY_DIR/deploy.config" ]]; then
    _ipw="$(tr -d '\r' < "$DEPLOY_DIR/deploy.config" | awk -F= '/^IPORTAL_PASSWORD=/{print substr($0,index($0,"=")+1); exit}')"
    if [[ -z "$_ipw" || "$_ipw" == 请填写* ]]; then
      log "warn: IPORTAL_PASSWORD empty; skip generating secrets.env"
    else
      log "generate secrets.env from deploy.config ..."
      tr -d '\r' < "$DEPLOY_DIR/deploy.config" \
        | grep -E '^(IPORTAL_PASSWORD|FILEVAULT_PASSWORD|ICORD_USERNAME|WMS_SERVER21_PASSWORD|WMS_FLUX_PASSWORD)=' \
        >"$AGENT_DIR/data/secrets.env" 2>/dev/null || true
    fi
    unset _ipw
  fi
fi

verify_deploy_version() {
  local manifest="$DEPLOY_DIR/deploy.version.json"
  if [[ ! -f "$manifest" ]]; then
    log "warn: missing deploy.version.json, skip version check"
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
    log "active version: $ver"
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

# agent 已从全量部署剔除：manifest 无 agent 时不校验；有旧 marker 只打印信息
if 'agent' in components:
    agent_marker = Path(agent_dir) / 'DEPLOY_VERSION.json'
    if agent_marker.is_file():
        with open(agent_marker, encoding='utf-8') as f:
            agent_ver = json.load(f)
        print(f"[version] OK agent DEPLOY_VERSION: {agent_ver.get('version', '')}")
    else:
        print(f"[version] warn agent DEPLOY_VERSION.json missing (manifest={manifest.get('version', '')})")
else:
    print("[version] skip agent check (not in this deploy)")

if failed:
    raise SystemExit(2)
PY
  then
    log "ERROR: version check failed (files may not be overwritten correctly)"
    exit 1
  fi
  log "version check passed"
}

# ---------- 4. desktop-agent ----------
restart_agent() {
  if [[ ! -f "$AGENT_DIR/run.py" ]]; then
    log "ERROR: missing $AGENT_DIR/run.py (agent not unpacked on Ubuntu)"
    ls -la "$AGENT_DIR" 2>/dev/null || true
    exit 1
  fi
  if [[ ! -f "$AGENT_DIR/scripts/ubuntu/start.sh" ]]; then
    log "ERROR: missing $AGENT_DIR/scripts/ubuntu/start.sh"
    exit 1
  fi

  cd "$AGENT_DIR"
  log "restart desktop-agent (Ubuntu) ..."
  # strip Windows CRLF so bash options like pipefail work
  find "$AGENT_DIR" -type f -name '*.sh' -print0 2>/dev/null | xargs -0 -r sed -i 's/\r$//' || true
  if [[ -f "$AGENT_DIR/.env" ]]; then
    sed -i 's/\r$//' "$AGENT_DIR/.env" || true
  fi

  python3 "$AGENT_DIR/run.py" stop || true
  # start.sh may install venv / playwright on first run
  if ! bash "$AGENT_DIR/scripts/ubuntu/start.sh"; then
    log "ERROR: start.sh failed"
    tail -n 80 "$AGENT_DIR/data/agent.log" 2>/dev/null || true
    tail -n 80 "$AGENT_DIR/data/executor.log" 2>/dev/null || true
    exit 1
  fi

  sleep 2
  if curl -sf "http://127.0.0.1:18081/health" >/dev/null; then
    log "Agent :18081 OK"
  else
    log "ERROR: Agent :18081 not responding (see logs below)"
    tail -n 80 "$AGENT_DIR/data/agent.log" 2>/dev/null || true
    exit 1
  fi
  if curl -sf "http://127.0.0.1:18080/health" >/dev/null; then
    log "Executor :18080 OK"
  else
    log "ERROR: Executor :18080 not responding (see logs below)"
    tail -n 80 "$AGENT_DIR/data/executor.log" 2>/dev/null || true
    exit 1
  fi
}

if [[ "$SKIP_AGENT_DEPLOY" == "1" || "$SKIP_AGENT_DEPLOY" == "true" || "$SKIP_AGENT_DEPLOY" == "yes" ]]; then
  log "SKIP_AGENT_DEPLOY=1: do not restart/update desktop-agent (leave running as-is)"
else
  restart_agent
fi
if [[ "$rollback_happened" -eq 1 ]]; then
  log "skip version sha check: live jar is the previous (rollback) copy"
  log "ERROR: new backend did not go live; previous frontend/backend still serving"
  exit 1
fi
verify_deploy_version
if [[ -f "$DEPLOY_DIR/scripts/deploy-control.sh" ]]; then
  bash "$DEPLOY_DIR/scripts/deploy-control.sh" mark-success || true
else
  ver="$(cat "$DEPLOY_DIR/active-version.txt" 2>/dev/null || true)"
  if [[ -n "$ver" ]]; then
    printf '%s\n' "$ver" >"$DEPLOY_DIR/last-success-version.txt"
    log "marked last-success version: $ver"
  fi
fi
log "deploy finished"






