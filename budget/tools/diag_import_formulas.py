# -*- coding: utf-8 -*-
import re
import zipfile
from collections import Counter
from pathlib import Path

p = Path(r"C:\Users\eva.zhan\Downloads\2026投产需求计划10.22_填0.xlsx")
out = Path(r"d:\new\pmcReport\budget\tools\diag_import_formulas.out.txt")
lines = []

def log(s=""):
    lines.append(s)
    print(s)

z = zipfile.ZipFile(p)
wb = z.read("xl/workbook.xml").decode("utf-8")
rels = z.read("xl/_rels/workbook.xml.rels").decode("utf-8")
sheets = []
for m in re.finditer(r'<sheet\b([^>]+)/>', wb):
    attrs = m.group(1)
    name = re.search(r'name="([^"]+)"', attrs).group(1)
    rid = re.search(r'r:id="([^"]+)"', attrs).group(1)
    sheets.append((name, rid))
rid_to_target = {}
for m in re.finditer(r'<Relationship\b([^>]+)/>', rels):
    attrs = m.group(1)
    rid = re.search(r'Id="([^"]+)"', attrs).group(1)
    target = re.search(r'Target="([^"]+)"', attrs).group(1)
    rid_to_target[rid] = target

log("sheets:")
detail_path = None
for name, rid in sheets:
    target = rid_to_target.get(rid, "?")
    log(f"  {name!r} -> {target}")
    if "投产明细" in name and "填写" in name:
        detail_path = "xl/" + target.lstrip("/") if not target.startswith("xl/") else target
        if target.startswith("../"):
            detail_path = "xl/" + target.replace("../", "")
        if not target.startswith("xl/") and not target.startswith("/"):
            detail_path = "xl/" + target

log(f"detail_path={detail_path}")
xml = z.read(detail_path).decode("utf-8")
log(f"xml_len={len(xml)}")
log(f"has shared formula t=shared: {'t=\"shared\"' in xml}")
log(f"count <f: {xml.count('<f')}")
log(f"count t=shared: {xml.count('t=\"shared\"')}")

# sample a Plan Output row: look for Item cell text
# find cells with Plan Output then nearby week cells
# Count cell types around data rows
f_only = 0
f_plus_v = 0
v_only = 0
inline = 0
shared_si = Counter()
# crude: for each <c ...>...</c> in first 200k of sheet data after row 3
cells = list(re.finditer(r'<c\b([^>]*)(?:/>|>(.*?)</c>)', xml, re.DOTALL))
log(f"cell_tags={len(cells)}")
types = Counter()
formula_cells = 0
value_no_f = 0
for m in cells:
    attrs, body = m.group(1), m.group(2) or ""
    ref = re.search(r'r="([A-Z]+)(\d+)"', attrs)
    if not ref:
        continue
    col, row = ref.group(1), int(ref.group(2))
    if row < 4:
        continue
    has_f = "<f" in body or "t=\"shared\"" in attrs or "t=\"shared\"" in body
    has_v = "<v>" in body
    if has_f:
        formula_cells += 1
        types["formula"] += 1
    elif has_v:
        value_no_f += 1
        types["value_only"] += 1
    else:
        types["other"] += 1

log(f"data_cell_formula={formula_cells} value_only={value_no_f} other={types['other']}")

# Find a few Plan Output item cells: look in shared strings
sst = z.read("xl/sharedStrings.xml").decode("utf-8") if "xl/sharedStrings.xml" in z.namelist() else ""
# find Plan Output index
si_idx = []
sis = re.findall(r"<si>(.*?)</si>", sst, re.DOTALL)
for i, si in enumerate(sis):
    texts = re.findall(r"<t[^>]*>([^<]*)</t>", si)
    t = "".join(texts)
    if t.strip() == "Plan Output":
        si_idx.append(i)
log(f"Plan Output sst indexes={si_idx[:10]} count={len(si_idx)}")

# find first Plan Output row
po_rows = []
if si_idx:
    idx = si_idx[0]
    for m in re.finditer(rf'<c r="M(\d+)"[^>]*t="s"[^>]*><v>{idx}</v></c>', xml):
        po_rows.append(int(m.group(1)))
    if not po_rows:
        for m in re.finditer(r'<c r="M(\d+)"[^>]*>(.*?)</c>', xml, re.DOTALL):
            body = m.group(2)
            if "Plan Output" in body:
                po_rows.append(int(m.group(1)))
log(f"Plan Output rows sample={po_rows[:8]} total_found={len(po_rows)}")

def col_name(n):
    s = ""
    while n:
        n, r = divmod(n - 1, 26)
        s = chr(65 + r) + s
    return s

# inspect week columns AY (51) around first PO row - PeriodColNo 51 is 2026/10/1
# Excel col 51 = AY
if po_rows:
    r = po_rows[0]
    log(f"inspect row {r}")
    for col in ["AY", "AZ", "BA", "S", "T", "AW"]:
        pat = rf'<c r="{col}{r}"([^>]*)(?:/>|>(.*?)</c>)'
        m = re.search(pat, xml, re.DOTALL)
        if not m:
            log(f"  {col}{r}: MISSING")
            continue
        attrs, body = m.group(1), m.group(2) or ""
        log(f"  {col}{r}: attrs={attrs.strip()[:80]} body={body[:180]!r}")

out.write_text("\n".join(lines), encoding="utf-8")
print("wrote", out)
