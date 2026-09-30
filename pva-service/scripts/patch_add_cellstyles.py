"""One-off: add missing cellStyles to styles.xml inside xlsx."""
import shutil
import sys
import zipfile
from pathlib import Path

CELL_STYLES = (
    '<cellStyles count="1">'
    '<cellStyle name="Normal" xfId="0" builtinId="0"/>'
    "</cellStyles>"
)


def patch(path: Path, out: Path) -> None:
    with zipfile.ZipFile(path) as zin, zipfile.ZipFile(out, "w") as zout:
        for info in zin.infolist():
            data = zin.read(info.filename)
            if info.filename == "xl/styles.xml":
                s = data.decode("utf-8")
                if "cellStyles" not in s:
                    s = s.replace("</styleSheet>", CELL_STYLES + "</styleSheet>")
                data = s.encode("utf-8")
            zout.writestr(info, data)


def main() -> None:
    src = Path(sys.argv[1])
    dst = Path(sys.argv[2]) if len(sys.argv) > 2 else src.with_name(src.stem + "-patched.xlsx")
    patch(src, dst)
    print("wrote", dst)


if __name__ == "__main__":
    main()
