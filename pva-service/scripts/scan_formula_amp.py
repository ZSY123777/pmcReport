import re
import sys
import zipfile

s = zipfile.ZipFile(sys.argv[1]).read(f"xl/worksheets/sheet{sys.argv[2]}.xml").decode("utf-8", errors="replace")
bad = 0
max_len = 0
max_addr = ""
for m in re.finditer(r"<f[^>]*>(.*?)</f>", s, re.DOTALL):
    body = m.group(1)
    if re.search(r"&(?!amp;|lt;|gt;|quot;|apos;)", body):
        bad += 1
        if bad <= 3:
            print("bad amp", body[:120])
    logical = body.replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
    if len(logical) > max_len:
        max_len = len(logical)
        max_addr = m.group(0)[:20]
print("bad amp count", bad, "max len", max_len)
