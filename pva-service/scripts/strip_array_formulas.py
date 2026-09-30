import re
import sys
import zipfile
from pathlib import Path

src, dst, sn = Path(sys.argv[1]), Path(sys.argv[2]), sys.argv[3]
key = f"xl/worksheets/sheet{sn}.xml"
with zipfile.ZipFile(src) as zin, zipfile.ZipFile(dst, "w", compression=zipfile.ZIP_DEFLATED) as zout:
    for info in zin.infolist():
        data = zin.read(info.filename)
        if info.filename == key:
            s = data.decode("utf-8")
            s = re.sub(r'<f t="array" ref="[^"]+">.*?</f>', "", s, flags=re.DOTALL)
            data = s.encode("utf-8")
        zout.writestr(info, data)
print("wrote", dst)
