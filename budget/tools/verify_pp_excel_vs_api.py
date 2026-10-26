# -*- coding: utf-8 -*-
"""对照 admin/202610W4.xlsx 与 pva-api sheet-data（需本机 8082）。"""
import json
import re
import sys
import urllib.parse
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
XLSX = ROOT / "pva-service/data/pp-upload/admin/202610W4.xlsx"
REPORT = Path(__file__).resolve().parent / "pp_verify_report.json"
API = "http://127.0.0.1:8082/pva-api/prod-demand-plan/sheet-data"

try:
    import openpyxl
except ImportError:
    print("pip install openpyxl")
    sys.exit(1)


def find_detail_sheet(wb):
    for name in wb.sheetnames:
        if "投产明细" in name or "填写" in name:
            return wb[name]
    return None


def header_map(sheet, header_row=3):
    row = sheet[header_row]
    m = {}
    for c in row:
        if c.value is None:
            continue
        t = str(c.value).strip()
        if t:
            m[t] = c.column
    return m


def week_cols(sheet, header_row=3, date_row=1):
    weeks = {}
    for col in range(1, sheet.max_column + 1):
        h = sheet.cell(header_row, col).value
        d1 = sheet.cell(date_row, col).value if date_row else None
        label = str(h).strip() if h is not None else ""
        if re.match(r"^\d{4}/", label) or (d1 and hasattr(d1, "year")):
            if hasattr(d1, "year"):
                key = d1.strftime("%Y/%m/%d").replace("/0", "/").replace("/0", "/")
                # normalize like 2026/10/15
                parts = key.split("/")
                key = f"{parts[0]}/{int(parts[1])}/{int(parts[2])}"
            else:
                key = label.split()[0]
            weeks[col] = key
    return weeks


def norm_label(s):
    s = str(s or "").strip().replace("//", "/")
    m = re.match(r"^(\d{4})/(\d{1,2})/(\d{1,2})", s)
    if m:
        return f"{m.group(1)}/{int(m.group(2))}/{int(m.group(3))}"
    return s


def fetch_api(project_code="500699-1"):
    q = urllib.parse.quote(project_code)
    url = f"{API}?versionNo=202610W4&browse=all&mc=admin&sheetKey=detail&rowOffset=0&rowLimit=500&q={q}"
    with urllib.request.urlopen(url, timeout=120) as r:
        return json.loads(r.read().decode("utf-8"))["data"]


def api_week_map(period_columns):
    m = {}
    for c in period_columns or []:
        if str(c.get("kind", "")).upper() not in ("WEEK", "") and not re.match(
            r"^\d{4}/", str(c.get("label", ""))
        ):
            if c.get("kind") != "WEEK":
                continue
        lab = norm_label(c.get("labelFull") or c.get("label"))
        if re.match(r"^\d{4}/", lab) or c.get("periodDate"):
            if not re.match(r"^\d{4}/", lab) and c.get("periodDate"):
                d = str(c["periodDate"])[:10]
                y, mo, da = d.split("-")
                lab = f"{y}/{int(mo)}/{int(da)}"
            m[lab] = c["key"]
    return m


def num(v):
    if v is None or v == "" or v == "-":
        return None
    try:
        return float(str(v).replace(",", ""))
    except ValueError:
        return None


def scan_excel(sheet, project_code="500699-1"):
    headers = header_map(sheet)
    item_col = headers.get("Item") or headers.get("item")
    code_col = headers.get("项目代码") or headers.get("ProjectCode")
    pc_col = headers.get("PC")
    stage_col = headers.get("ProcessStage") or headers.get("制程")
    fac_col = headers.get("BatchQty") or headers.get("厂区")
    weeks = week_cols(sheet)
    hits = []
    for r in range(4, sheet.max_row + 1):
        code = sheet.cell(r, code_col).value if code_col else None
        if str(code or "").strip() != project_code:
            continue
        item = str(sheet.cell(r, item_col).value or "")
        if "plan" not in item.lower() or "input" not in item.lower():
            continue
        row_vals = {}
        for col, wk in weeks.items():
            v = sheet.cell(r, col).value
            n = num(v)
            if n is not None and n != 0:
                row_vals[norm_label(wk)] = n
        hits.append(
            {
                "row": r,
                "pc": str(sheet.cell(r, pc_col).value or "").strip() if pc_col else "",
                "stage": str(sheet.cell(r, stage_col).value or "").strip() if stage_col else "",
                "factory": str(sheet.cell(r, fac_col).value or "").strip() if fac_col else "",
                "item": item.strip(),
                "weeks": row_vals,
            }
        )
    return hits


def match_api_row(ex_row, api_rows):
    for r in api_rows:
        if str(r.get("Item", "")).strip().lower() != ex_row["item"].lower():
            continue
        if ex_row["pc"] and str(r.get("PC", "")).strip() != ex_row["pc"]:
            continue
        if ex_row["factory"] and str(r.get("BatchQty", "")).strip() != ex_row["factory"]:
            continue
        return r
    return None


def main():
    if not XLSX.is_file():
        print("missing", XLSX)
        return 1
    wb = openpyxl.load_workbook(XLSX, data_only=True)
    sheet = find_detail_sheet(wb)
    if not sheet:
        print("no detail sheet")
        return 1
    excel_rows = scan_excel(sheet)
    api = fetch_api()
    api_rows = api.get("rows") or []
    wmap = api_week_map(api.get("periodColumns") or [])
    year_total_key = None
    for c in api.get("periodColumns") or []:
        if "2026" in str(c.get("label", "")) and "total" in str(c.get("label", "")).lower():
            year_total_key = c["key"]
            break

    report = {"excel_pi_rows": len(excel_rows), "mismatches": [], "matched": []}
    for ex in excel_rows:
        ar = match_api_row(ex, api_rows)
        if not ar:
            report["mismatches"].append({"excel": ex, "error": "no api row"})
            continue
        week_diffs = []
        for lab, ev in ex["weeks"].items():
            pk = wmap.get(lab)
            if not pk:
                week_diffs.append({"week": lab, "excel": ev, "api": None, "reason": "no column"})
                continue
            av = num(ar.get(pk))
            if av is None and ev == 0:
                continue
            if av is None or abs(av - ev) > 0.01:
                week_diffs.append({"week": lab, "excel": ev, "api": av, "key": pk})
        ex_sum = sum(ex["weeks"].get(k, 0) for k in ex["weeks"] if k.startswith("2026/"))
        api_total = num(ar.get(year_total_key)) if year_total_key else None
        entry = {
            "item": ex["item"],
            "pc": ex["pc"],
            "factory": ex["factory"],
            "excel_2026_week_sum": ex_sum,
            "api_2026_total": api_total,
            "week_diffs": week_diffs,
        }
        if week_diffs or (api_total is not None and abs(api_total - ex_sum) > 0.05):
            report["mismatches"].append(entry)
        else:
            report["matched"].append(entry)

    REPORT.write_text(json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8")
    print("excel PI rows", len(excel_rows))
    print("matched", len(report["matched"]), "mismatches", len(report["mismatches"]))
    print("report", REPORT)
    for m in report["mismatches"][:5]:
        print(json.dumps(m, ensure_ascii=False)[:500])
    return 0 if not report["mismatches"] else 2


if __name__ == "__main__":
    sys.exit(main())
