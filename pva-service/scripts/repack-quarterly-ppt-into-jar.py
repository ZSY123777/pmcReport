#!/usr/bin/env python3
"""Replace quarterly PPT template entry in fat jar with plaintext zip (DLP may encrypt .pptx in jar)."""
import shutil
import sys
import zipfile
from pathlib import Path

ENTRY = "BOOT-INF/classes/quarterly/Y26-quarter-template.bin"
MAGIC = b"PK\x03\x04"


def main() -> int:
    if len(sys.argv) != 3:
        print(
            "usage: repack-quarterly-ppt-into-jar.py <pva-service.jar> <plain-template.bin>",
            file=sys.stderr,
        )
        return 2
    jar_path = Path(sys.argv[1]).resolve()
    tpl_path = Path(sys.argv[2]).resolve()
    if not jar_path.is_file():
        print("jar missing:", jar_path, file=sys.stderr)
        return 1
    if not tpl_path.is_file():
        print("template missing:", tpl_path, file=sys.stderr)
        return 1
    plain = tpl_path.read_bytes()
    if not plain.startswith(MAGIC):
        print("template not zip PK:", tpl_path, "head=", plain[:8].hex(), file=sys.stderr)
        return 1

    with zipfile.ZipFile(jar_path, "r") as zin:
        if ENTRY not in zin.namelist():
            print("entry missing in jar:", ENTRY, file=sys.stderr)
            return 1
        cur = zin.read(ENTRY)
        if cur.startswith(MAGIC) and cur == plain:
            print("jar template already plain, skip")
            return 0

    backup = jar_path.with_suffix(".jar.bak-qr-ppt")
    shutil.copy2(jar_path, backup)
    tmp = jar_path.with_suffix(".jar.repack-qr-tmp")
    try:
        with zipfile.ZipFile(jar_path, "r") as zin, zipfile.ZipFile(tmp, "w") as zout:
            for info in zin.infolist():
                data = plain if info.filename == ENTRY else zin.read(info.filename)
                ni = zipfile.ZipInfo(filename=info.filename, date_time=info.date_time)
                ni.compress_type = info.compress_type
                ni.external_attr = info.external_attr
                ni.internal_attr = info.internal_attr
                ni.flag_bits = info.flag_bits
                ni.create_system = info.create_system
                zout.writestr(ni, data)
        tmp.replace(jar_path)
    finally:
        if tmp.exists() and tmp != jar_path:
            tmp.unlink(missing_ok=True)

    with zipfile.ZipFile(jar_path, "r") as z:
        head = z.read(ENTRY)[:4]
    if head != MAGIC:
        print("repack failed, head=", head.hex(), file=sys.stderr)
        shutil.copy2(backup, jar_path)
        return 1
    print("repacked plain quarterly ppt into", jar_path)
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
