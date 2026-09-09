#!/usr/bin/env bash
# Ubuntu 端：解压前端、重�?jar、重�?desktop-agent
set -euo pipefail

# Caller (ubuntu-run) may pass DEPLOY_DIR / AGENT_DIR �?those must win over deploy.config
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
    log "warn: 未找�?$CONFIG_FILE，使用环境变量默认�?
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
      REMOTE_DIR|REMOTE_AGENT_DIR|SPRING_PROFILE|JAVA_OPTS|BACKEND_JAR_NAME|POI_SERVICE_PORT|IPORTAL_PASSWORD|FILEVAULT_PASSWORD|ICORD_USERNAME)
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
  log "后端 pid=$(cat "$DEPLOY_DIR/poi-service.pid")"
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
        log "后端健康检�?OK: $u"
        return 0
      fi
    done
    sleep 2
  done
  return 1
}

frontend_check() {
  # nginx: root=$DEPLOY_DIR/dist, 多页应用: dist/<app>/index.html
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
  log "ERROR: 找不到旧 jar 备份，无法回滚后端（$JAR_BAK_PATH 不存在）"
  return 1
}

restore_frontend_from_backup_if_needed() {
  if [[ -d "$DIST_BAK_PATH" ]]; then
    rm -rf "$DIST_PATH" 2>/dev/null || true
    mv "$DIST_BAK_PATH" "$DIST_PATH"
  fi
}

# ---------- 1. 前端（先解压�?temp，校验通过后再提交�?----------
if [[ ! -f "$DEPLOY_DIR/dist.zip" ]]; then
  log "ERROR: 未找�?$DEPLOY_DIR/dist.zip（前端未更新�?
  exit 1
fi

rm -rf "$DIST_NEW_PATH"
mkdir -p "$DIST_NEW_PATH"

log "解压前端 dist.zip -> temp: $DIST_NEW_PATH"
# Python 解压：兼�?Windows zip 反斜杠路�?python3 - "$DEPLOY_DIR/dist.zip" "$DIST_NEW_PATH" <<'PY'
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
  log "ERROR: 解压后缺�?$DIST_NEW_PATH/main/index.html"
  exit 1
fi
log "前端新版本已解压完成: $DIST_NEW_PATH/main/index.html"

# ---------- 2. 后端（备份旧 jar -> 启动�?jar -> 健康检查；失败则回滚并重启�?jar�?----------
if [[ ! -f "$NEW_JAR_PATH" ]]; then
  log "ERROR: 未找到新后端 jar: $NEW_JAR_PATH"
  exit 1
fi

if [[ -f "$JAR_PATH" ]]; then
  cp -f "$JAR_PATH" "$JAR_BAK_PATH"
  log "已备份旧后端 jar: $JAR_BAK_PATH"
else
  log "warn: 未找到旧后端 jar�?JAR_PATH），回滚能力受限"
fi

stop_backend

# 只有在新 jar 位于 .new 时才 mv；兼容旧上传方式（NEW_JAR_PATH == JAR_PATH�?if [[ "$NEW_JAR_PATH" != "$JAR_PATH" ]]; then
  mv -f "$NEW_JAR_PATH" "$JAR_PATH"
fi

start_backend "$JAR_PATH"

if ! wait_backend_health; then
  log "ERROR: 新后端启动失败，准备回滚旧后端并重启..."
  if restore_backend_from_backup; then
    rollback_happened=1
    log "后端已回滚到旧版本并恢复健康。前端仍保持�?dist（未提交新版本）�?
  else
    log "ERROR: 回滚后端仍失败（已破�?无法恢复）�?
    exit 1
  fi
else
  log "后端新版本健�?OK，提交前�?dist 新版�?.."

  # ---------- 3. 提交前端 dist（失败则回滚前后端） ----------
  if [[ -d "$DIST_BAK_PATH" ]]; then rm -rf "$DIST_BAK_PATH"; fi
  if [[ -d "$DIST_PATH" ]]; then
    mv "$DIST_PATH" "$DIST_BAK_PATH"
  fi
  mv "$DIST_NEW_PATH" "$DIST_PATH"

  if ! frontend_check; then
    log "ERROR: 前端提交后校验失败，回滚前后端到旧版本并重启..."
    rollback_happened=1
    restore_frontend_from_backup_if_needed
    restore_backend_from_backup || exit 1
  else
    log "前端提交并校�?OK: http://127.0.0.1/main/"
  fi
fi

# ---------- 3. agent 凭证 ----------
mkdir -p "$AGENT_DIR/data"
if [[ -f "$AGENT_DIR/data/secrets.env" ]]; then
  log "agent secrets.env 已就�?
elif [[ -f "$DEPLOY_DIR/deploy.config" ]]; then
  log "�?deploy.config 生成 secrets.env ..."
  tr -d '\r' < "$DEPLOY_DIR/deploy.config" \
    | grep -E '^(IPORTAL_PASSWORD|FILEVAULT_PASSWORD|ICORD_USERNAME)=' \
    >"$AGENT_DIR/data/secrets.env" 2>/dev/null || true
fi

verify_deploy_version() {
  local manifest="$DEPLOY_DIR/deploy.version.json"
  if [[ ! -f "$manifest" ]]; then
    log "warn: 未找�?deploy.version.json，跳过版本校�?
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
    log "当前版本: $ver"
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
    log "ERROR: 版本校验失败（文件可能未正确覆盖�?
    exit 1
  fi
  log "版本校验通过"
}

# ---------- 4. desktop-agent ----------
restart_agent() {
  if [[ ! -f "$AGENT_DIR/run.py" ]]; then
    log "ERROR: 未找�?$AGENT_DIR/run.py（agent 未正确解压到 Ubuntu�?
    ls -la "$AGENT_DIR" 2>/dev/null || true
    exit 1
  fi
  if [[ ! -f "$AGENT_DIR/scripts/ubuntu/start.sh" ]]; then
    log "ERROR: 未找�?$AGENT_DIR/scripts/ubuntu/start.sh"
    exit 1
  fi

  cd "$AGENT_DIR"
  log "重启 desktop-agent (Ubuntu) ..."
  # 去掉 Windows CRLF，避�?set: pipefail 无效选项
  find "$AGENT_DIR" -type f -name '*.sh' -print0 2>/dev/null | xargs -0 -r sed -i 's/\r$//' || true
  if [[ -f "$AGENT_DIR/.env" ]]; then
    sed -i 's/\r$//' "$AGENT_DIR/.env" || true
  fi

  python3 "$AGENT_DIR/run.py" stop || true
  # start.sh 首次会装 venv / playwright，可能较�?  if ! bash "$AGENT_DIR/scripts/ubuntu/start.sh"; then
    log "ERROR: start.sh 失败"
    tail -n 80 "$AGENT_DIR/data/agent.log" 2>/dev/null || true
    tail -n 80 "$AGENT_DIR/data/executor.log" 2>/dev/null || true
    exit 1
  fi

  sleep 2
  if curl -sf "http://127.0.0.1:18081/health" >/dev/null; then
    log "Agent :18081 OK"
  else
    log "ERROR: Agent :18081 未响应（日志见下�?
    tail -n 80 "$AGENT_DIR/data/agent.log" 2>/dev/null || true
    exit 1
  fi
  if curl -sf "http://127.0.0.1:18080/health" >/dev/null; then
    log "Executor :18080 OK"
  else
    log "ERROR: Executor :18080 未响应（日志见下�?
    tail -n 80 "$AGENT_DIR/data/executor.log" 2>/dev/null || true
    exit 1
  fi
}

restart_agent
verify_deploy_version
if [[ "$rollback_happened" -eq 1 ]]; then
  log "部署完成（已回滚到上一个前后端版本�?
else
  if [[ -f "$DEPLOY_DIR/scripts/deploy-control.sh" ]]; then
    bash "$DEPLOY_DIR/scripts/deploy-control.sh" mark-success || true
  else
    ver="$(cat "$DEPLOY_DIR/active-version.txt" 2>/dev/null || true)"
    if [[ -n "$ver" ]]; then
      printf '%s\n' "$ver" >"$DEPLOY_DIR/last-success-version.txt"
      log "已标记上次成功版�? $ver"
    fi
  fi
  log "部署完成"
fi
