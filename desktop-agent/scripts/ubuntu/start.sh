#!/usr/bin/env bash
# scripts/ubuntu -> desktop-agent 根目录
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
cd "$ROOT"

mkdir -p data/downloads data/staging data/chrome-profile data/tasks data

if [[ -f "$ROOT/data/secrets.env" ]]; then
  export EXECUTOR_SECRETS_FILE="$ROOT/data/secrets.env"
fi

# Windows 本机 .env 含 D:\ 路径，不能在 Ubuntu source；强制用 ubuntu 模板
use_ubuntu_env=0
if [[ ! -f "$ROOT/.env" ]]; then
  use_ubuntu_env=1
elif grep -qE '([A-Za-z]:\\|D:/|C:/)' "$ROOT/.env" 2>/dev/null; then
  echo "[warn] .env contains Windows paths — replacing with .env.ubuntu.example"
  use_ubuntu_env=1
fi
if [[ "$use_ubuntu_env" -eq 1 ]]; then
  if [[ ! -f "$ROOT/.env.ubuntu.example" ]]; then
    echo "[error] missing .env.ubuntu.example"
    exit 1
  fi
  cp "$ROOT/.env.ubuntu.example" "$ROOT/.env"
  sed -i "s|/home/l/local/desktop-agent|$ROOT|g" "$ROOT/.env"
fi

# 安全加载 .env（分号等特殊字符不能用 source）
while IFS= read -r line || [[ -n "$line" ]]; do
  line="${line%$'\r'}"
  line="${line%%#*}"
  [[ -z "${line//[[:space:]]/}" ]] && continue
  [[ "$line" != *=* ]] && continue
  key="${line%%=*}"
  val="${line#*=}"
  key="${key%"${key##*[![:space:]]}"}"
  key="${key#"${key%%[![:space:]]*}"}"
  export "$key=$val"
done < "$ROOT/.env"

ensure_python_venv_pkg() {
  if python3 -c "import venv, ensurepip" 2>/dev/null; then
    return 0
  fi
  echo "[warn] python3-venv 未就绪，尝试安装 ..."
  install_cmd=(apt-get install -y python3.10-venv python3-pip)
  if [[ -n "${SUDO_PASS:-}" ]]; then
    echo "$SUDO_PASS" | sudo -S apt-get update -qq
    echo "$SUDO_PASS" | sudo -S DEBIAN_FRONTEND=noninteractive "${install_cmd[@]}"
  elif sudo -n true 2>/dev/null; then
    sudo apt-get update -qq
    sudo DEBIAN_FRONTEND=noninteractive "${install_cmd[@]}"
  else
    echo "[error] Ubuntu 缺少 python3-venv。"
    echo "        请在服务器执行一次："
    echo "        sudo apt-get update && sudo apt-get install -y python3.10-venv python3-pip"
    exit 1
  fi
  if ! python3 -c "import venv, ensurepip" 2>/dev/null; then
    echo "[error] 安装 python3-venv 后仍不可用"
    exit 1
  fi
}

venv_usable() {
  local dir="$1"
  [[ -f "$dir/.venv/bin/activate" ]] || return 1
  [[ -x "$dir/.venv/bin/python" ]] || return 1
  "$dir/.venv/bin/python" -c "import sys" 2>/dev/null || return 1
  return 0
}

setup_venv() {
  local dir="$1"
  local req="$2"
  local need_install=0
  if ! venv_usable "$dir"; then
    echo "[info] create venv: $dir/.venv"
    rm -rf "$dir/.venv"
    if ! python3 -m venv "$dir/.venv"; then
      echo "[error] python3 -m venv failed: $dir/.venv"
      exit 1
    fi
    need_install=1
  fi
  if [[ ! -f "$dir/.venv/bin/activate" ]]; then
    echo "[error] venv broken (no activate): $dir/.venv"
    exit 1
  fi
  # shellcheck disable=SC1091
  source "$dir/.venv/bin/activate"
  if [[ "$need_install" -eq 1 ]] || [[ "${FORCE_PIP_INSTALL:-0}" == "1" ]]; then
    pip install -q -U pip
    pip install -q -r "$req"
  else
    # 已有 venv：只补缺，已安装则很快跳过
    pip install -q -r "$req"
  fi
  deactivate
}

wait_apt_lock() {
  local i
  for i in $(seq 1 60); do
    if ! fuser /var/lib/dpkg/lock-frontend >/dev/null 2>&1 \
      && ! pgrep -x unattended-upgr >/dev/null 2>&1 \
      && ! pgrep -x apt-get >/dev/null 2>&1; then
      return 0
    fi
    echo "[info] 等待 apt 空闲 ($i/60) ..."
    sleep 10
  done
  echo "[error] 等待 apt 锁超时"
  exit 1
}

ensure_system_packages() {
  # unixodbc 已装时 ldconfig 偶发无输出；有 odbcinst / dpkg 即认为 OK
  if command -v odbcinst >/dev/null 2>&1; then
    echo "[info] unixodbc already present (odbcinst)"
    return 0
  fi
  if dpkg -s unixodbc >/dev/null 2>&1; then
    echo "[info] unixodbc already present (dpkg)"
    return 0
  fi
  if ldconfig -p 2>/dev/null | grep -q 'libodbc\.so'; then
    echo "[info] unixodbc already present (ldconfig)"
    return 0
  fi
  local missing=(unixodbc unixodbc-dev)
  echo "[warn] 安装系统依赖: ${missing[*]}"
  wait_apt_lock
  if [[ -n "${SUDO_PASS:-}" ]]; then
    echo "$SUDO_PASS" | sudo -S DEBIAN_FRONTEND=noninteractive apt-get install -y "${missing[@]}"
  elif sudo -n true 2>/dev/null; then
    sudo DEBIAN_FRONTEND=noninteractive apt-get install -y "${missing[@]}"
  else
    echo "[error] 缺少 libodbc，请执行: sudo apt-get install -y unixodbc unixodbc-dev"
    exit 1
  fi
}

ensure_python_venv_pkg
ensure_system_packages

echo "[1/3] Preparing ubuntu-executor venv ..."
setup_venv "$ROOT/ubuntu-executor" "$ROOT/ubuntu-executor/requirements.txt"
# shellcheck disable=SC1091
source "$ROOT/ubuntu-executor/.venv/bin/activate"
# Chromium 只在本机未装过时下载（首次慢，之后跳过）
if [[ ! -d "$HOME/.cache/ms-playwright" ]] || [[ "${FORCE_PLAYWRIGHT_INSTALL:-0}" == "1" ]]; then
  echo "[info] install playwright chromium (first time, may take minutes) ..."
  python -m playwright install chromium
else
  echo "[info] playwright chromium already present, skip download"
fi
deactivate

echo "[2/3] Preparing ubuntu-agent venv ..."
setup_venv "$ROOT/ubuntu-agent" "$ROOT/ubuntu-agent/requirements.txt"

stop_port() {
  local port="$1"
  if command -v fuser >/dev/null 2>&1; then
    fuser -k "${port}/tcp" >/dev/null 2>&1 || true
  fi
}

stop_port 18080
stop_port 18081
stop_port 18082

echo "[3/3] Starting services ..."
# shellcheck disable=SC1091
source "$ROOT/ubuntu-executor/.venv/bin/activate"
nohup python "$ROOT/ubuntu-executor/main.py" >"$ROOT/data/executor.log" 2>&1 &
echo $! >"$ROOT/data/executor.pid"
deactivate

# shellcheck disable=SC1091
source "$ROOT/ubuntu-agent/.venv/bin/activate"
nohup python "$ROOT/ubuntu-agent/main.py" --serve >"$ROOT/data/agent.log" 2>&1 &
echo $! >"$ROOT/data/agent.pid"
deactivate

sleep 2
curl -sS "http://127.0.0.1:18080/health" || true
echo
curl -sS "http://127.0.0.1:18081/health" || true
echo
if command -v node >/dev/null 2>&1; then
  echo "[4/4] Starting maa-rpa MFA on :18082 ..."
  missing=""
  for bin in xdotool import xclip; do
    command -v "$bin" >/dev/null 2>&1 || missing="$missing $bin"
  done
  if [[ -n "$missing" ]]; then
    echo "[warn] 缺少${missing}。Ubuntu MFA 只截 Chrome 窗口再点击，请安装 xdotool imagemagick xclip"
  fi
  if [[ -z "${DISPLAY:-}${MAA_DISPLAY:-}" ]] && ! command -v Xvfb >/dev/null 2>&1; then
    echo "[warn] 没有图形桌面，也没有 Xvfb。截图点击需要 xvfb"
  fi
  if [[ ! -d "$ROOT/maa-rpa/node_modules" ]]; then
    (cd "$ROOT/maa-rpa" && npm install --omit=dev)
  fi
  PORT=18082 nohup node "$ROOT/maa-rpa/backend/server.js" >"$ROOT/data/maa-rpa.log" 2>&1 &
  echo $! >"$ROOT/data/maa-rpa.pid"
else
  echo "[warn] 未找到 node，MFA（18082）未启动"
fi

echo "Agent ready on :18081 (executor :18080, MFA :18082)"
echo "Stop: bash $ROOT/stop.sh  or  python3 $ROOT/run.py stop"
