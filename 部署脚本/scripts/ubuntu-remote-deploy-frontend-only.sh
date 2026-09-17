#!/usr/bin/env bash
# Swap live dist/ from dist.zip only (no jar/agent restart)
set -euo pipefail

DEPLOY_DIR="${DEPLOY_DIR:-/home/l/local/budget}"
DIST_PATH="$DEPLOY_DIR/dist"
TS="$(date +%Y%m%d%H%M%S)"
BACKUP_DIR="$DEPLOY_DIR/.rollback"
DIST_BAK_PATH="$BACKUP_DIR/dist.bak.$TS"
DIST_NEW_PATH="$BACKUP_DIR/dist.new.$TS"

log() { echo "[frontend-deploy] $*"; }

if [[ ! -f "$DEPLOY_DIR/dist.zip" ]]; then
  log "ERROR: dist.zip not found: $DEPLOY_DIR/dist.zip"
  exit 1
fi

rm -rf "$DIST_NEW_PATH"
mkdir -p "$DIST_NEW_PATH"

log "unzip dist.zip -> $DIST_NEW_PATH"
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
  log "ERROR: missing main/index.html after unzip"
  exit 1
fi

if [[ -d "$DIST_NEW_PATH/pvaInventoryEdit" ]]; then
  log "OK pvaInventoryEdit/ present"
else
  log "warn: pvaInventoryEdit/ missing in zip"
fi

if [[ -d "$DIST_PATH" ]]; then
  rm -rf "$DIST_BAK_PATH"
  mv "$DIST_PATH" "$DIST_BAK_PATH"
  log "backed up old dist -> $DIST_BAK_PATH"
fi

mv "$DIST_NEW_PATH" "$DIST_PATH"
log "live dist -> $DIST_PATH"

if curl -sf "http://127.0.0.1/main/" >/dev/null 2>&1; then
  log "nginx /main/ OK"
else
  log "warn: curl /main/ failed (nginx may need reload)"
fi

log "done"
