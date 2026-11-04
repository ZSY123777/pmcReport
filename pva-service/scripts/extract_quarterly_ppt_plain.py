"""Copy plaintext quarterly PPT template (PK zip) to OUT (.bin).

Windows DLP often encrypts *.pptx on disk; Java/POI then sees ciphertext (head 0x62 0x14).
Prefer resources *.bin and data/ cache; extension .bin usually stays plaintext.
"""
import os
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
OUT = (
    Path(sys.argv[1])
    if len(sys.argv) > 1
    else ROOT / "data" / "quarterly-report-template" / "quarterly-report-template.bin"
)

CANDIDATES = [
    ROOT / "data" / "quarterly-report-template" / "quarterly-report-template.bin",
    ROOT / "src" / "main" / "resources" / "quarterly" / "Y26-quarter-template.bin",
    ROOT / "src" / "main" / "resources" / "quarterly" / "Y26-quarter-template.pptx",
    ROOT / "src" / "main" / "resources" / "quarterly" / "quarterly-report-template.pptx",
]

ENV_SOURCE = "QUARTERLY_PPT_TEMPLATE_SOURCE"


def is_pptx_zip(data: bytes) -> bool:
    return len(data) >= 4 and data[:2] == b"PK"


def main() -> int:
    extra = os.environ.get(ENV_SOURCE, "").strip()
    if extra:
        CANDIDATES.insert(0, Path(extra))

    chosen = None
    data = b""
    tried = []
    for path in CANDIDATES:
        if not path.is_file():
            tried.append("%s (missing)" % path)
            continue
        raw = path.read_bytes()
        if is_pptx_zip(raw):
            chosen = path
            data = raw
            break
        tried.append("%s (head=%s size=%s)" % (path, list(raw[:8]), len(raw)))

    if chosen is None:
        sys.stderr.write("not pptx zip after read; tried:\n  %s\n" % "\n  ".join(tried))
        return 1

    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_bytes(data)
    check = OUT.read_bytes()[:2]
    if check != b"PK":
        sys.stderr.write(
            "wrote from %s but re-read not PK: %s\n" % (chosen, list(OUT.read_bytes()[:8]))
        )
        return 1
    print(OUT.resolve())
    print(len(data))
    print("source=%s" % chosen)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
