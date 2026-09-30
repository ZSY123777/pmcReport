import re
import sys
import zipfile

sn = sys.argv[2]
s = zipfile.ZipFile(sys.argv[1]).read(f"xl/worksheets/sheet{sn}.xml").decode("utf-8", errors="replace")
for m in re.finditer(r"<f(?![^>]*t=\"array\")[^>]*>(.*?)</f>", s, re.DOTALL):
    body = m.group(1).replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
    if len(body) > 200:
        print("--- sheet", sn, "len", len(body))
        print(body[:800])
        break
