#!/usr/bin/env bash
# 精确激活指定部署版本（Ubuntu）——禁止 latest / 隐式回退。
#
# 用法:
#   DEPLOY_DIR=/home/l/local/budget AGENT_DIR=/home/l/local/desktop-agent \
#     bash activate-exact-version.sh 1014003
#   bash activate-exact-version.sh --version 1014003 --mark-success
#   bash activate-exact-version.sh 1014003 --agent-only
#   bash activate-exact-version.sh 1014003 --stage-only   # 只铺文件，不跑 deploy.sh
#
# 修复点:
#   1. 必须显式版本号（MddNNN）
#   2. jar 按名取 poi-service.jar，禁止随便拿第一个
#   3. 仅当 release 含 desktop-agent.tgz（或 --agent-only）才解压/写标记/校验 Agent
#   4. 成功后写 active-version.txt；可选 --mark-success
#   5. 无 agent 包时：不动远端 agent，deploy.sh 传 SKIP_AGENT_DEPLOY=1，不校验 Agent health
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
DEPLOY_DIR="${DEPLOY_DIR:-/home/l/local/budget}"
AGENT_DIR="${AGENT_DIR:-/home/l/local/desktop-agent}"
VERSION=""
AGENT_ONLY=0
STAGE_ONLY=0
MARK_SUCCESS=0
VERIFY_TIMEOUT_SEC="${VERIFY_TIMEOUT_SEC:-90}"
BACKEND_JAR_NAME="${BACKEND_JAR_NAME:-poi-service.jar}"
PVA_JAR_NAME="${PVA_JAR_NAME:-pva-service.jar}"
# 默认跟随「全量不含 agent」：无 tgz 则跳过；显式 0 且有 tgz 才更新
SKIP_AGENT_DEPLOY="${SKIP_AGENT_DEPLOY:-1}"

log() { echo "[activate-exact] $*"; }
die() { log "ERROR: $*"; exit 1; }

usage() {
  cat <<EOF
用法: activate-exact-version.sh <version> [选项]
       activate-exact-version.sh --version <version> [选项]

选项:
  --version ID       精确版本号（也可作第一个位置参数）
  --agent-only       只同步 Agent 并重启 Agent，不换前后端（要求 release 有 desktop-agent.tgz）
  --stage-only       只铺 releases 文件到 live，不执行 deploy.sh
  --mark-success     激活成功后写入 last-success-version.txt
  -h, --help         帮助

环境变量:
  DEPLOY_DIR  AGENT_DIR  BACKEND_JAR_NAME  PVA_JAR_NAME  SKIP_PVA_SERVICE  SKIP_AGENT_DEPLOY  VERIFY_TIMEOUT_SEC
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --version)
      VERSION="${2:-}"; shift 2 ;;
    --agent-only)
      AGENT_ONLY=1; shift ;;
    --stage-only)
      STAGE_ONLY=1; shift ;;
    --mark-success)
      MARK_SUCCESS=1; shift ;;
    -h|--help)
      usage; exit 0 ;;
    -*)
      die "未知参数: $1" ;;
    *)
      if [[ -z "$VERSION" ]]; then
        VERSION="$1"; shift
      else
        die "多余参数: $1"
      fi
      ;;
  esac
done

VERSION="$(printf '%s' "${VERSION:-${DEPLOY_VERSION:-}}" | tr -d '\r' | xargs)"
[[ -n "$VERSION" ]] || die "必须传入精确版本号（版本中控列表里的 version）"
case "$VERSION" in
  latest|new|list|active|last-success|LATEST|NEW)
    die "禁止使用别名 '$VERSION'，必须传列表中的精确版本号"
    ;;
esac
# MddNNN：月1-2位 + 日2位 + 序号3位
if ! [[ "$VERSION" =~ ^([1-9]|1[0-2])(0[1-9]|[12][0-9]|3[01])[0-9]{3}$ ]]; then
  die "非法版本号: '$VERSION'（期望如 831001、1014003）"
fi

RELEASES_DIR="$DEPLOY_DIR/releases"
REL="$RELEASES_DIR/$VERSION"
ACTIVE_FILE="$DEPLOY_DIR/active-version.txt"
LAST_OK_FILE="$DEPLOY_DIR/last-success-version.txt"
MANIFEST_LIVE="$DEPLOY_DIR/deploy.version.json"

[[ -d "$REL" ]] || die "版本目录不存在: $REL"
[[ -f "$REL/manifest.json" ]] || die "缺少 manifest.json: $REL/manifest.json"

resolve_poi_jar() {
  local prefer="$REL/$BACKEND_JAR_NAME"
  if [[ -f "$prefer" ]]; then
    printf '%s\n' "$prefer"
    return 0
  fi
  local found=()
  while IFS= read -r -d '' f; do
    local base
    base="$(basename "$f")"
    [[ "$base" == "$PVA_JAR_NAME" ]] && continue
    found+=("$f")
  done < <(find "$REL" -maxdepth 1 -type f -name '*.jar' -print0 2>/dev/null)

  if [[ ${#found[@]} -eq 1 ]]; then
    printf '%s\n' "${found[0]}"
    return 0
  fi
  if [[ ${#found[@]} -gt 1 ]]; then
    for f in "${found[@]}"; do
      base="$(basename "$f")"
      case "$base" in
        poi-service*.jar|poi-service.jar)
          printf '%s\n' "$f"
          return 0
          ;;
      esac
    done
    die "release 含多个 jar 且无 $BACKEND_JAR_NAME: ${found[*]}"
  fi
  return 1
}

write_agent_version_marker() {
  local marker="$AGENT_DIR/DEPLOY_VERSION.json"
  local src="$REL/agent-version.json"
  mkdir -p "$AGENT_DIR"
  if [[ -f "$src" ]]; then
    python3 - "$src" "$marker" "$VERSION" <<'PY'
import json, sys
from pathlib import Path
src, dst, ver = sys.argv[1:4]
obj = json.loads(Path(src).read_text(encoding="utf-8"))
if not isinstance(obj, dict):
    obj = {}
obj["version"] = ver
Path(dst).write_text(json.dumps(obj, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
PY
  else
    python3 - "$marker" "$VERSION" <<'PY'
import json, sys, datetime
from pathlib import Path
dst, ver = sys.argv[1:3]
obj = {
    "version": ver,
    "builtAt": datetime.datetime.now().astimezone().isoformat(timespec="seconds"),
    "component": "desktop-agent",
}
Path(dst).write_text(json.dumps(obj, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
PY
  fi
  log "DEPLOY_VERSION.json version=$VERSION (written AFTER tgz)"
}

verify_agent_version() {
  local expect="$1" timeout="$2"
  local deadline=$((SECONDS + timeout))
  local last=""
  while (( SECONDS < deadline )); do
    if out="$(curl -sf --max-time 3 http://127.0.0.1:18081/health 2>/dev/null)"; then
      got="$(python3 -c 'import json,sys; d=json.loads(sys.argv[1]); print(d.get("deployVersion") or d.get("version") or "")' "$out" 2>/dev/null || true)"
      last="$got"
      if [[ "$got" == "$expect" ]]; then
        log "verify agent deployVersion=$got OK"
        return 0
      fi
    else
      last="health unreachable"
    fi
    sleep 2
  done
  die "激活后 Agent 未报告目标版本 $expect（最后: $last）。检查 $AGENT_DIR/DEPLOY_VERSION.json 与 $REL"
}

restart_agent_only() {
  if [[ -f "$AGENT_DIR/scripts/ubuntu/start.sh" ]]; then
    (cd "$AGENT_DIR" && python3 "$AGENT_DIR/run.py" stop || true)
    bash "$AGENT_DIR/scripts/ubuntu/start.sh"
  elif [[ -f "$AGENT_DIR/run.py" ]]; then
    (cd "$AGENT_DIR" && python3 "$AGENT_DIR/run.py" stop || true)
    (cd "$AGENT_DIR" && nohup python3 "$AGENT_DIR/run.py" --serve >/tmp/desktop-agent-activate.log 2>&1 &)
  else
    die "找不到 Agent 启动入口: $AGENT_DIR"
  fi
}

HAVE_AGENT_TGZ=0
[[ -f "$REL/desktop-agent.tgz" ]] && HAVE_AGENT_TGZ=1

# --agent-only 必须带包；普通激活：无包或 SKIP_AGENT_DEPLOY=1 则不动 agent
DO_AGENT=0
if [[ "$AGENT_ONLY" == "1" ]]; then
  [[ "$HAVE_AGENT_TGZ" == "1" ]] || die "agent-only 失败：版本 $VERSION 的 release 无 desktop-agent.tgz（请用 ubuntu-agent-run 单独部署 agent）"
  DO_AGENT=1
elif [[ "$HAVE_AGENT_TGZ" == "1" && "$SKIP_AGENT_DEPLOY" != "1" && "$SKIP_AGENT_DEPLOY" != "true" && "$SKIP_AGENT_DEPLOY" != "yes" ]]; then
  DO_AGENT=1
fi

log "version=$VERSION"
log "DEPLOY_DIR=$DEPLOY_DIR"
log "AGENT_DIR=$AGENT_DIR"
log "agentOnly=$AGENT_ONLY stageOnly=$STAGE_ONLY markSuccess=$MARK_SUCCESS haveAgentTgz=$HAVE_AGENT_TGZ doAgent=$DO_AGENT skipAgentDeploy=$SKIP_AGENT_DEPLOY"

# --- Agent 包：仅明确要更新时才解压/写标记 ---
if [[ "$DO_AGENT" == "1" ]]; then
  remote_parent="$(dirname "$AGENT_DIR")"
  mkdir -p "$remote_parent"
  tar -xzf "$REL/desktop-agent.tgz" -C "$remote_parent"
  chmod +x "$AGENT_DIR/run.py" "$AGENT_DIR/scripts/ubuntu/"*.sh 2>/dev/null || true
  log "agent unpacked -> $AGENT_DIR"
  write_agent_version_marker
else
  log "SKIP agent: leave remote desktop-agent unchanged (no tgz and/or SKIP_AGENT_DEPLOY=1)"
fi

if [[ "$AGENT_ONLY" == "1" ]]; then
  restart_agent_only
  sleep 2
  verify_agent_version "$VERSION" "$VERIFY_TIMEOUT_SEC"
  printf '%s\n' "$VERSION" >"$ACTIVE_FILE"
  [[ "$MARK_SUCCESS" == "1" ]] && printf '%s\n' "$VERSION" >"$LAST_OK_FILE"
  log "OK agent-only activate $VERSION"
  exit 0
fi

# --- 铺前端 / 后端 ---
if [[ -f "$REL/dist.zip" ]]; then
  cp -f "$REL/dist.zip" "$DEPLOY_DIR/dist.zip"
  log "dist.zip -> $DEPLOY_DIR/dist.zip"
else
  log "warn: release 无 dist.zip，deploy.sh 将沿用现有前端包（若有）"
fi

mkdir -p "$DEPLOY_DIR/jar"
poi_jar="$(resolve_poi_jar || true)"
[[ -n "${poi_jar:-}" ]] || die "版本 $VERSION 缺少 $BACKEND_JAR_NAME"
cp -f "$poi_jar" "$DEPLOY_DIR/jar/${BACKEND_JAR_NAME}.new"
log "$(basename "$poi_jar") -> $DEPLOY_DIR/jar/${BACKEND_JAR_NAME}.new"

SKIP_PVA_SERVICE="${SKIP_PVA_SERVICE:-0}"
if [[ -f "$DEPLOY_DIR/deploy.config" ]]; then
  cfg_skip="$(grep -E '^[[:space:]]*SKIP_PVA_SERVICE=' "$DEPLOY_DIR/deploy.config" 2>/dev/null | tail -n 1 | cut -d= -f2- | tr -d '\r' | tr -d ' ' || true)"
  [[ -n "$cfg_skip" ]] && SKIP_PVA_SERVICE="$cfg_skip"
fi
if [[ "$SKIP_PVA_SERVICE" == "1" || "$SKIP_PVA_SERVICE" == "true" || "$SKIP_PVA_SERVICE" == "yes" ]]; then
  rm -f "$DEPLOY_DIR/jar/${PVA_JAR_NAME}.new" 2>/dev/null || true
  log "SKIP_PVA_SERVICE=1"
elif [[ -f "$REL/$PVA_JAR_NAME" ]]; then
  cp -f "$REL/$PVA_JAR_NAME" "$DEPLOY_DIR/jar/${PVA_JAR_NAME}.new"
  log "$PVA_JAR_NAME -> $DEPLOY_DIR/jar/${PVA_JAR_NAME}.new"
fi

cp -f "$REL/manifest.json" "$MANIFEST_LIVE"
printf '%s\n' "$VERSION" >"$ACTIVE_FILE"
log "manifest + active-version.txt = $VERSION"

if [[ "$STAGE_ONLY" == "1" ]]; then
  log "stage-only: 已铺好，请自行执行: DEPLOY_DIR=$DEPLOY_DIR AGENT_DIR=$AGENT_DIR SKIP_AGENT_DEPLOY=$SKIP_AGENT_DEPLOY bash $DEPLOY_DIR/deploy.sh"
  exit 0
fi

DEPLOY_SH="$DEPLOY_DIR/deploy.sh"
if [[ ! -f "$DEPLOY_SH" ]]; then
  # 仓库脚本回退（本机开发机上可能直接跑）
  if [[ -f "$SCRIPT_DIR/ubuntu-remote-deploy.sh" ]]; then
    DEPLOY_SH="$SCRIPT_DIR/ubuntu-remote-deploy.sh"
  else
    die "找不到 deploy.sh: $DEPLOY_DIR/deploy.sh"
  fi
fi

# 无 agent 包时强制跳过重启，避免 deploy.sh 因 agent health 失败
if [[ "$DO_AGENT" != "1" ]]; then
  SKIP_AGENT_DEPLOY=1
fi

log "running deploy.sh (SKIP_AGENT_DEPLOY=$SKIP_AGENT_DEPLOY) ..."
DEPLOY_DIR="$DEPLOY_DIR" AGENT_DIR="$AGENT_DIR" DEPLOY_VERSION="$VERSION" \
  SKIP_AGENT_DEPLOY="$SKIP_AGENT_DEPLOY" \
  BACKEND_JAR_NEW_PATH="$DEPLOY_DIR/jar/${BACKEND_JAR_NAME}.new" \
  bash "$DEPLOY_SH"

if [[ "$DO_AGENT" == "1" ]]; then
  # 仅实际更新了 agent 时才重写标记并校验 health
  write_agent_version_marker
  verify_agent_version "$VERSION" "$VERIFY_TIMEOUT_SEC"
else
  log "SKIP agent version verify (agent not part of this activate)"
fi

printf '%s\n' "$VERSION" >"$ACTIVE_FILE"
if [[ "$MARK_SUCCESS" == "1" ]]; then
  printf '%s\n' "$VERSION" >"$LAST_OK_FILE"
  log "last-success-version.txt = $VERSION"
fi

log "OK exact version $VERSION is active"
