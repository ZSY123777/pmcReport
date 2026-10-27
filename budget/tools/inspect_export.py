import zipfile, re, sys
p = r"d:\new\pmcReport\budget\tools\export_check2.xlsx"
z = zipfile.ZipFile(p)
names = z.namelist()
print("files:", len(names))
# find detail and yield sheet
for n in names:
    if n.startswith("xl/worksheets/sheet") and n.endswith(".xml"):
        xml = z.read(n).decode("utf-8", errors="replace")
        if "投产明细" in xml or "良率" in xml or len(xml) > 100000:
            # extract first few formulas
            fs = re.findall(r"<f[^>]*>([^<]{0,300})</f>", xml)
            print(n, "formulas:", len(fs), "size:", len(xml))
            seen = set()
            for f in fs[:20]:
                key = re.sub(r"\$?[A-Z]+\$?\d+", "X", f)
                if key in seen: continue
                seen.add(key)
                print("  F:", f[:200])
            # row 3 cells
            m = re.search(r"<row r=\"3\"[^>]*>(.*?)</row>", xml, re.S)
            if m:
                cells = re.findall(r"<c [^>]*r=\"([A-Z]+\d+)\"[^>]*>(.*?)</c>", m.group(1))
                print("  row3 cells:", len(cells))
                for ref, body in cells[-15:]:
                    print("   ", ref, body[:80])
z.close()
