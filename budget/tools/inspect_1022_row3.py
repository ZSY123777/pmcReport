import glob
import re
import zipfile

files = glob.glob(r"C:\Users\eva.zhan\Downloads\*20261022*.xlsx")
if not files:
    raise SystemExit("no file")
p = files[0]
print("file:", p)

z = zipfile.ZipFile(p)
wb = z.read("xl/workbook.xml").decode("utf-8")
sheets = re.findall(r'<sheet [^>]*name="([^"]+)"[^>]*r:id="([^"]+)"', wb)
rels = z.read("xl/_rels/workbook.xml.rels").decode("utf-8")
rid_to = {}
for rid, target in re.findall(r'Id="([^"]+)" Target="([^"]+)"', rels):
    rid_to[rid] = target.replace("../", "")
strings = re.findall(r"<t[^>]*>([^<]*)</t>", z.read("xl/sharedStrings.xml").decode("utf-8"))


def col_idx(ref):
    m = re.match(r"([A-Z]+)", ref)
    s = m.group(1)
    n = 0
    for c in s:
        n = n * 26 + (ord(c) - 64)
    return n


for name, rid in sheets:
    if "投产明细" not in name or "填写" not in name:
        continue
    target = rid_to[rid].lstrip("/")
    f = "xl/" + target.split("/")[-1] if "worksheets" in target else "xl/" + target
    if not f.startswith("xl/worksheets"):
        f = "xl/worksheets/" + target.split("/")[-1]
    xml = z.read(f).decode("utf-8")
    row3 = re.search(r'<row r="3"[^>]*>(.*?)</row>', xml, re.S)
    cells = re.findall(r'<c r="([A-Z]+3)"([^>]*)>(.*?)</c>', row3.group(1), re.S)
    print("sheet:", name)
    for ref, attrs, inner in sorted(cells, key=lambda x: col_idx(x[0])):
        ci = col_idx(ref)
        if ci < 14 or ci > 112:
            continue
        v = ""
        if 't="s"' in attrs:
            m = re.search(r"<v>(\d+)</v>", inner)
            if m:
                v = strings[int(m.group(1))][:60]
        else:
            m = re.search(r"<v>([^<]*)</v>", inner)
            if m:
                v = m.group(1)
        if ci in (15, 16, 17, 18, 19, 20, 63, 67, 71, 75) or (v and ci >= 14):
            print(f"  col={ci:3d} {ref:5s} {v!r}")

z.close()
