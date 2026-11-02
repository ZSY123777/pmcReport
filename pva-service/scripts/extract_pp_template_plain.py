"""Locate a plaintext PP template (PK zip) and copy to OUT.

Windows DLP often encrypts *.xlsx on disk; Python read_bytes() then sees ciphertext
(head 0x62 0x14 ...). Prefer sibling .bin / data/pp-bundled plaintext copies.
"""
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "data" / "pp-bundled" / "PP_ProdDemandPlan_template.xlsx"

CANDIDATES = [
    ROOT / "src" / "main" / "resources" / "excel" / "PP_ProdDemandPlan_template.bin",
    ROOT / "data" / "pp-bundled" / "PP_ProdDemandPlan_template.xlsx",
    ROOT / "data" / "pp-bundled" / "PP_ProdDemandPlan_template.bin",
    ROOT / "src" / "main" / "resources" / "excel" / "PP_ProdDemandPlan_template.xlsx",
]


def is_xlsx_zip(data: bytes) -> bool:
    return len(data) >= 4 and data[:2] == b"PK"


def main() -> int:
    chosen = None
    data = b""
    tried = []
    for path in CANDIDATES:
        if not path.is_file():
            tried.append("%s (missing)" % path)
            continue
        raw = path.read_bytes()
        if is_xlsx_zip(raw):
            chosen = path
            data = raw
            break
        tried.append("%s (head=%s size=%s)" % (path, list(raw[:8]), len(raw)))

    if chosen is None:
        sys.stderr.write("not xlsx zip after read; tried:\n  %s\n" % "\n  ".join(tried))
        return 1

    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_bytes(data)
    check = OUT.read_bytes()[:2]
    if check != b"PK":
        sys.stderr.write(
            "wrote from %s but re-read not PK (DLP re-encrypt on .xlsx?): %s\n"
            % (chosen, list(OUT.read_bytes()[:8]))
        )
        return 1
    print(OUT.resolve())
    print(len(data))
    print("source=%s" % chosen)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
