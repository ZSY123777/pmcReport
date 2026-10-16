#!/usr/bin/env bash
# 第三方 Agent 脚本（Ubuntu）：按版本中控所选 version 精确激活部署。
#
# 用法（在 Ubuntu 上）:
#   bash /home/l/local/desktop-agent/scripts/activate_exact_version.sh 1014003
#   bash .../activate_exact_version.sh --version 1014003 --mark-success
#   bash .../activate_exact_version.sh 1014003 --agent-only
#
# 必须传入列表里的精确版本号，禁止 latest。
set -euo pipefail

AGENT_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
# 常见布局: /home/l/local/desktop-agent 与 /home/l/local/budget 并列
LOCAL_PARENT="$(dirname "$AGENT_ROOT")"
DEPLOY_DIR="${DEPLOY_DIR:-$LOCAL_PARENT/budget}"
AGENT_DIR="${AGENT_DIR:-$AGENT_ROOT}"

# 优先用部署目录里的脚本副本，其次仓库 部署脚本/scripts（开发机）
CORE=""
for candidate in \
  "$DEPLOY_DIR/scripts/activate-exact-version.sh" \
  "$LOCAL_PARENT/budget/scripts/activate-exact-version.sh" \
  "$(cd "$AGENT_ROOT/.." 2>/dev/null && pwd)/部署脚本/scripts/activate-exact-version.sh"
do
  if [[ -n "$candidate" && -f "$candidate" ]]; then
    CORE="$candidate"
    break
  fi
done

if [[ -z "$CORE" ]]; then
  echo "[agent-activate] ERROR: 找不到 activate-exact-version.sh" >&2
  echo "  请确认已同步到 \$DEPLOY_DIR/scripts/ 或仓库 部署脚本/scripts/" >&2
  exit 1
fi

echo "[agent-activate] core=$CORE"
echo "[agent-activate] DEPLOY_DIR=$DEPLOY_DIR"
echo "[agent-activate] AGENT_DIR=$AGENT_DIR"

export DEPLOY_DIR AGENT_DIR
exec bash "$CORE" "$@"
