#!/usr/bin/env bash
# 确保 poi-service(:8081) 与 pva-service(:8082) 同时在线；只重启挂掉的那个
set -euo pipefail

DEPLOY_DIR="${DEPLOY_DIR:-/home/l/local/budget}"
SCRIPT_DIR="${SCRIPT_DIR:-$DEPLOY_DIR/scripts}"
POI_PORT="${POI_SERVICE_PORT:-8081}"
PVA_PORT="${PVA_SERVICE_PORT:-8082}"

log() { echo "[ensure-both] $*"; }

poi_healthy() {
  curl -sf "http://127.0.0.1:${POI_PORT}/poi-api/test/health" >/dev/null 2>&1
}

pva_healthy() {
  curl -sf "http://127.0.0.1:${PVA_PORT}/pva-api/health" >/dev/null 2>&1
}

log "check poi + pva (different ports 8081/8082, can run together)"

if poi_healthy; then
  log "poi-service OK on :${POI_PORT}"
else
  log "poi-service DOWN on :${POI_PORT}, restarting ..."
  chmod +x "$SCRIPT_DIR/restart-poi-remote.sh"
  DEPLOY_DIR="$DEPLOY_DIR" bash "$SCRIPT_DIR/restart-poi-remote.sh"
fi

if pva_healthy; then
  log "pva-service OK on :${PVA_PORT}"
else
  log "pva-service DOWN on :${PVA_PORT}, restarting ..."
  chmod +x "$SCRIPT_DIR/restart-pva-remote.sh"
  DEPLOY_DIR="$DEPLOY_DIR" bash "$SCRIPT_DIR/restart-pva-remote.sh"
fi

echo "===SUMMARY==="
echo "poi_health=$(poi_healthy && echo 200 || echo 000)"
echo "pva_health=$(pva_healthy && echo 200 || echo 000)"
ss -ltnp 2>/dev/null | grep -E ":${POI_PORT} |:${PVA_PORT} " || true

if ! poi_healthy || ! pva_healthy; then
  log "ERROR: one or both services still down"
  exit 1
fi

log "OK poi + pva both healthy"
