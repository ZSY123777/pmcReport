import re
import sys
import zipfile
from pathlib import Path


def main() -> None:
    path = Path(sys.argv[1])
    wb = zipfile.ZipFile(path).read("xl/workbook.xml").decode("utf-8", errors="replace")
    sheets = re.findall(r"<sheet ", wb)
    ids = [int(x) for x in re.findall(r'localSheetId="(\d+)"', wb)]
    print("sheet count", len(sheets))
    if ids:
        print("definedName localSheetId min/max", min(ids), max(ids))
        bad = [i for i in ids if i >= len(sheets)]
        print("localSheetId >= sheet count", len(bad))


if __name__ == "__main__":
    main()
