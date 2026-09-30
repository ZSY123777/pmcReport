import re
import sys
import zipfile
from pathlib import Path

s = zipfile.ZipFile(sys.argv[1]).read("xl/styles.xml").decode("utf-8", errors="replace")
fonts = int(re.search(r'<fonts count="(\d+)"', s).group(1))
fills = int(re.search(r'<fills count="(\d+)"', s).group(1))
borders = int(re.search(r'<borders count="(\d+)"', s).group(1))
xfs = int(re.search(r'<cellXfs count="(\d+)"', s).group(1))
print("fonts", fonts, "fills", fills, "borders", borders, "xfs", xfs)
bad = []
for m in re.finditer(r'<xf\b([^/]*)/>', s):
    attrs = m.group(1)
    fi = re.search(r'fontId="(\d+)"', attrs)
    fill = re.search(r'fillId="(\d+)"', attrs)
    bi = re.search(r'borderId="(\d+)"', attrs)
    if fi and int(fi.group(1)) >= fonts:
        bad.append("fontId " + fi.group(1))
    if fill and int(fill.group(1)) >= fills:
        bad.append("fillId " + fill.group(1))
    if bi and int(bi.group(1)) >= borders:
        bad.append("borderId " + bi.group(1))
print("bad xf refs", len(bad), bad[:10])
