#!/usr/bin/env bash
# 部署 / 重启 java 期间加锁，避免 ensure-prod watchdog 与 ubuntu-run 抢进程。
# 用法:
#   source lib-deploy-lock.sh
#   DEPLOY_DIR=/home/l/local/budget deploy_lock_acquire "my-script"
#   trap deploy_lock_release EXIT

deploy_lock_default_dir() {
  printf '%s' "${DEPLOY_DIR:-/home/l/local/budget}"
}

deploy_lock_path() {
  printf '%s/.deploy-in-progress' "$(deploy_lock_default_dir)"
}

# 锁超过该秒数视为陈旧（进程僵死、脚本被 kill -9），允许清掉
deploy_lock_stale_sec() {
  printf '%s' "${DEPLOY_LOCK_STALE_SEC:-7200}"
}

_deploy_lock_read_pid() {
  local f="$1"
  [[ -f "$f" ]] || return 1
  sed -n 's/^pid=//p' "$f" 2>/dev/null | head -n1
}

deploy_lock_clear_if_stale() {
  local f
  f="$(deploy_lock_path)"
  [[ -f "$f" ]] || return 0
  local pid age now mtime
  pid="$(_deploy_lock_read_pid "$f")"
  now="$(date +%s)"
  mtime="$(stat -c %Y "$f" 2>/dev/null || echo "$now")"
  age=$(( now - mtime ))
  if [[ -n "$pid" ]] && kill -0 "$pid" 2>/dev/null; then
    return 0
  fi
  if [[ "$age" -ge "$(deploy_lock_stale_sec)" ]]; then
    rm -f "$f"
  elif [[ -z "$pid" ]]; then
  # 无 pid 且文件很新：仍视为有效
    :
  elif ! kill -0 "$pid" 2>/dev/null; then
    # 持有锁的进程已退出但未满 stale 时间：仍保留几分钟，防止 deploy 刚结束与健康检查竞态
    if [[ "$age" -ge 120 ]]; then
      rm -f "$f"
    fi
  fi
}

deploy_lock_is_active() {
  deploy_lock_clear_if_stale
  [[ -f "$(deploy_lock_path)" ]]
}

deploy_lock_summary() {
  local f
  f="$(deploy_lock_path)"
  if [[ -f "$f" ]]; then
    tr '\n' ' ' <"$f" 2>/dev/null || cat "$f"
  else
    printf '%s' ""
  fi
}

deploy_lock_acquire() {
  local who="${1:-$(basename "${BASH_SOURCE[1]:-script}")}"
  local f
  f="$(deploy_lock_path)"
  deploy_lock_clear_if_stale
  if [[ -f "$f" ]]; then
    echo "[deploy-lock] ERROR: already locked: $(deploy_lock_summary)" >&2
    return 1
  fi
  mkdir -p "$(deploy_lock_default_dir)"
  {
    echo "pid=$$"
    echo "who=$who"
    echo "started=$(date -Iseconds 2>/dev/null || date)"
  } >"$f"
}

deploy_lock_release() {
  rm -f "$(deploy_lock_path)"
}