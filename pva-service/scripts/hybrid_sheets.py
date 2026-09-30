import sys
import zipfile
from pathlib import Path

TEMPLATE = Path(r"D:/new/pmcReport/pva-service/src/main/resources/bottleneck/bn-export-template.xlsx")


def main() -> None:
    export = Path(sys.argv[1])
    nums = [int(x) for x in sys.argv[2].split(",")]
    out = Path(sys.argv[3])
    swap = [f"xl/worksheets/sheet{n}.xml" for n in nums]
    with zipfile.ZipFile(TEMPLATE) as zt:
        base = {i.filename: zt.read(i.filename) for i in zt.infolist()}
    with zipfile.ZipFile(export) as ze:
        for name in swap:
            base[name] = ze.read(name)
    with zipfile.ZipFile(out, "w", compression=zipfile.ZIP_DEFLATED) as zout:
        for k, v in base.items():
            zout.writestr(k, v)
    print("wrote", out, "sheets", nums)


if __name__ == "__main__":
    main()
