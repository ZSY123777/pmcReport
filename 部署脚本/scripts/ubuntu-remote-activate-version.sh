#!/usr/bin/env bash
# 从 releases/<version>/ 激活指定版本（不重新打包）
set -euo pipefail

DEPLOY_DIR="${DEPLOY_DIR:-/home/l/local/budget}"
AGENT_DIR="${AGENT_DIR:-/home/l/local/desktop-agent}"
TARGET_VERSION="${DEPLOY_VERSION:-}"
RELEASES_DIR="$DEPLOY_DIR/releases"

log() { echo "[version] $*"; }

if [[ -z "$TARGET_VERSION" || "$TARGET_VERSION" == "latest" || "$TARGET_VERSION" == "new" ]]; then
  log "ERROR: 需要 DEPLOY_VERSION=<月日序号，如 831001>"
  exit 1
fi

REL="$RELEASES_DIR/$TARGET_VERSION"
MANIFEST="$REL/manifest.json"
if [[ ! -f "$MANIFEST" ]]; then
  log "ERROR: 未找到版本 $TARGET_VERSION（$MANIFEST 不存在）"
  log "可用版本："
  ls -1 "$RELEASES_DIR" 2>/dev/null | tail -n 20 || true
  exit 1
fi

log "激活版本: $TARGET_VERSION"

copy_if_exists() {
  local src="$1" dst="$2" label="$3"
  if [[ -f "$src" ]]; then
    mkdir -p "$(dirname "$dst")"
    cp -f "$src" "$dst"
    log "  OK $label -> $dst"
    return 0
  fi
  return 1
}

# agent
if [[ -f "$REL/desktop-agent.tgz" ]]; then
  remote_parent="$(dirname "$AGENT_DIR")"
  mkdir -p "$remote_parent"
  tar -xzf "$REL/desktop-agent.tgz" -C "$remote_parent"
  chmod +x "$AGENT_DIR/run.py" "$AGENT_DIR/scripts/ubuntu/"*.sh 2>/dev/null || true
  log "  OK agent unpacked -> $AGENT_DIR"
fi

# frontend zip for deploy.sh
if [[ -f "$REL/dist.zip" ]]; then
  cp -f "$REL/dist.zip" "$DEPLOY_DIR/dist.zip"
  log "  OK dist.zip -> $DEPLOY_DIR/dist.zip"
fi

# backend jar -> .new for deploy.sh
JAR_NAME="${BACKEND_JAR_NAME:-poi-service.jar}"
if [[ -f "$REL/$JAR_NAME" ]]; then
  mkdir -p "$DEPLOY_DIR/jar"
  cp -f "$REL/$JAR_NAME" "$DEPLOY_DIR/jar/${JAR_NAME}.new"
  log "  OK $JAR_NAME -> $DEPLOY_DIR/jar/${JAR_NAME}.new"
fi

PVA_JAR_NAME="${PVA_JAR_NAME:-pva-service.jar}"
SKIP_PVA_SERVICE="${SKIP_PVA_SERVICE:-0}"
if [[ -f "$DEPLOY_DIR/deploy.config" ]]; then
  cfg_skip="$(grep -E '^[[:space:]]*SKIP_PVA_SERVICE=' "$DEPLOY_DIR/deploy.config" 2>/dev/null | tail -n 1 | cut -d= -f2- | tr -d '\r' | tr -d ' ' || true)"
  if [[ -n "$cfg_skip" ]]; then
    SKIP_PVA_SERVICE="$cfg_skip"
  fi
fi
if [[ "$SKIP_PVA_SERVICE" == "1" || "$SKIP_PVA_SERVICE" == "true" || "$SKIP_PVA_SERVICE" == "yes" ]]; then
  log "  SKIP_PVA_SERVICE=1: not staging pva jar"
  rm -f "$DEPLOY_DIR/jar/${PVA_JAR_NAME}.new" 2>/dev/null || true
elif [[ -f "$REL/$PVA_JAR_NAME" ]]; then
  mkdir -p "$DEPLOY_DIR/jar"
  cp -f "$REL/$PVA_JAR_NAME" "$DEPLOY_DIR/jar/${PVA_JAR_NAME}.new"
  log "  OK $PVA_JAR_NAME -> $DEPLOY_DIR/jar/${PVA_JAR_NAME}.new"
fi

cp -f "$MANIFEST" "$DEPLOY_DIR/deploy.version.json"
printf '%s\n' "$TARGET_VERSION" >"$DEPLOY_DIR/active-version.txt"

log "版本 $TARGET_VERSION 已就绪，请执行 deploy.sh 完成重启与校验"
