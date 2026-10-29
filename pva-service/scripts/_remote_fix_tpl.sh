#!/bin/bash
set -e
DIR=/home/l/local/budget/data/pp-bundled
BIN=$DIR/PP_ProdDemandPlan_template.bin
XLSX=$DIR/PP_ProdDemandPlan_template.xlsx
mkdir -p "$DIR"
ls -la "$DIR" || true
python3 <<'PY'
from pathlib import Path
dir = Path("/home/l/local/budget/data/pp-bundled")
for name in ["PP_ProdDemandPlan_template.bin", "PP_ProdDemandPlan_template.xlsx"]:
    p = dir / name
    if not p.exists():
        print(name, "MISSING")
        continue
    b = p.read_bytes()[:8]
    print(name, p.stat().st_size, list(b), "PK" if b[:2]==b"PK" else "BAD")
PY
if [[ -f "$BIN" ]]; then
  cp -f "$BIN" "$XLSX"
fi
python3 <<'PY'
from pathlib import Path
p = Path("/home/l/local/budget/data/pp-bundled/PP_ProdDemandPlan_template.xlsx")
b = p.read_bytes()[:8]
print("FINAL", p.stat().st_size, list(b), "PK" if b[:2]==b"PK" else "BAD")
if b[:2] != b"PK":
    raise SystemExit(2)
PY
# clear stale export caches
find "$DIR" -maxdepth 1 -type f -name 'pp-export-*.xlsx' -delete 2>/dev/null || true
echo FIX_OK
