import re
import sys
import zipfile
from pathlib import Path

path = Path(sys.argv[1])
wb = zipfile.ZipFile(path).read("xl/workbook.xml").decode("utf-8", errors="replace")
for i, m in enumerate(re.finditer(r'<sheet name="([^"]+)"[^>]+r:id="([^"]+)"[^>]*sheetId="(\d+)"', wb), 1):
    print(i, "sheetId", m.group(3), m.group(1), m.group(2))
