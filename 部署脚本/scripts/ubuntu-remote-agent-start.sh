#!/usr/bin/env bash
# Ubuntu: start desktop-agent only (no frontend / jar)
set -euo pipefail

AGENT_DIR="${AGENT_DIR:-/home/l/local/desktop-agent}"

strip_cr() { printf '%s' "${1//$'\r'/}"; }
AGENT_DIR="$(strip_cr "$AGENT_DIR")"

log() { echo "[agent] $*"; }

if [[ ! -f "$AGENT_DIR/run.py" ]]; then
  log "ERROR: 未找到 $AGENT_DIR/run.py"
  ls -la "$AGENT_DIR" 2>/dev/null || true
  exit 1
fi
if [[ ! -f "$AGENT_DIR/scripts/ubuntu/start.sh" ]]; then
  log "ERROR: 未找到 $AGENT_DIR/scripts/ubuntu/start.sh"
  exit 1
fi

cd "$AGENT_DIR"
log "AGENT_DIR=$AGENT_DIR"

# 去掉 Windows CRLF，避免 set: pipefail 无效选项
find "$AGENT_DIR" -type f -name '*.sh' -print0 2>/dev/null | xargs -0 -r sed -i 's/\r$//' || true
if [[ -f "$AGENT_DIR/.env" ]]; then
  sed -i 's/\r$//' "$AGENT_DIR/.env" || true
fi
if [[ -f "$AGENT_DIR/data/secrets.env" ]]; then
  sed -i 's/\r$//' "$AGENT_DIR/data/secrets.env" || true
fi

log "stop old agent ..."
python3 "$AGENT_DIR/run.py" stop || true

# 服务器上若残留 Windows .env，删掉让 start.sh 用 ubuntu 模板重建
if [[ -f "$AGENT_DIR/.env" ]] && grep -qE '([A-Za-z]:\\|D:/|C:/)' "$AGENT_DIR/.env" 2>/dev/null; then
  log "remove Windows .env on server"
  rm -f "$AGENT_DIR/.env"
fi

log "start agent ..."
# 仅清理半残 venv；完整可用的 .venv 保留，避免每次重装几百 MB
for v in ubuntu-executor/.venv ubuntu-agent/.venv; do
  if [[ -d "$AGENT_DIR/$v" && ! -f "$AGENT_DIR/$v/bin/activate" ]]; then
    log "remove broken $v"
    rm -rf "$AGENT_DIR/$v"
  fi
done
export SUDO_PASS="${SUDO_PASS:-}"
if ! bash "$AGENT_DIR/scripts/ubuntu/start.sh"; then
  log "ERROR: start.sh 失败"
  tail -n 80 "$AGENT_DIR/data/agent.log" 2>/dev/null || true
  tail -n 80 "$AGENT_DIR/data/executor.log" 2>/dev/null || true
  exit 1
fi

sleep 4
if curl -sf "http://127.0.0.1:18080/health" >/dev/null; then
  log "Executor :18080 OK"
else
  log "ERROR: Executor :18080 未响应（日志见下）"
  tail -n 80 "$AGENT_DIR/data/executor.log" 2>/dev/null || true
  exit 1
fi
if curl -sf "http://127.0.0.1:18081/health" >/dev/null; then
  log "Agent :18081 OK"
else
  log "ERROR: Agent :18081 未响应（日志见下）"
  tail -n 80 "$AGENT_DIR/data/agent.log" 2>/dev/null || true
  exit 1
fi

log "desktop-agent 已在 Ubuntu 就绪"
