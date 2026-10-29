"""Read PP template via Windows DLP (transparent decrypt) and write ASCII-named plain xlsx."""
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / "src" / "main" / "resources" / "excel" / "PP_ProdDemandPlan_template.xlsx"
OUT = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "data" / "pp-bundled" / "PP_ProdDemandPlan_template.xlsx"

data = SRC.read_bytes()
if len(data) < 4 or data[:2] != b"PK":
    sys.stderr.write("not xlsx zip after read, head=%s size=%s\n" % (list(data[:8]), len(data)))
    sys.exit(1)
OUT.parent.mkdir(parents=True, exist_ok=True)
OUT.write_bytes(data)
# verify without relying on DLP: re-open and check
check = OUT.read_bytes()[:2]
if check != b"PK":
    sys.stderr.write("wrote but re-read not PK (DLP re-encrypt?): %s\n" % list(OUT.read_bytes()[:8]))
    sys.exit(1)
print(OUT.resolve())
print(len(data))
