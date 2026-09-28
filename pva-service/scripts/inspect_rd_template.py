# -*- coding: utf-8 -*-
import re
import zipfile
import xml.etree.ElementTree as ET
from pathlib import Path

NS = {"m": "http://schemas.openxmlformats.org/spreadsheetml/2006/main"}


def main():
    p = list(Path("D:/h").glob("*9.24.xlsm"))[0]
    print("file", p)
    with zipfile.ZipFile(p) as z:
        wb_xml = z.read("xl/workbook.xml").decode("utf-8")
        for m in re.finditer('name="([^"]+)"', wb_xml):
            if "sheet" in wb_xml[max(0, m.start() - 40) : m.start()]:
                continue
            print("sheet:", m.group(1))

        rels = ET.fromstring(z.read("xl/_rels/workbook.xml.rels"))
        rid_to = {
            el.get("Id"): el.get("Target")
            for el in rels
            if el.tag.endswith("Relationship")
        }
        wb = ET.fromstring(wb_xml.encode("utf-8"))
        target = None
        for el in wb.findall(".//m:sheet", NS):
            if el.get("name") == "结果":
                rid = el.get(
                    "{http://schemas.openxmlformats.org/officeDocument/2006/relationships}id"
                )
                target = "xl/" + rid_to[rid].lstrip("/")
                break
        if not target:
            print("no 结果 sheet")
            return
        print("path", target)
        root = ET.fromstring(z.read(target))
        merges = root.find("m:mergeCells", NS)
        n_merge = 0 if merges is None else len(list(merges))
        print("mergeCells", n_merge)

        sst = ET.fromstring(z.read("xl/sharedStrings.xml"))
        strings = []
        for si in sst:
            parts = [
                (t.text or "")
                for t in si.iter()
                if t.tag.endswith("}t")
            ]
            strings.append("".join(parts))

        sheet_data = root.find("m:sheetData", NS)
        for row_el in sheet_data.findall("m:row", NS):
            r = int(row_el.get("r"))
            if r < 8 or r > 22:
                continue
            b_val = c_val = g_val = None
            for c in row_el.findall("m:c", NS):
                ref = c.get("r")
                col = re.match(r"([A-Z]+)", ref).group(1)
                if col not in ("B", "C", "G"):
                    continue
                v = c.find("m:v", NS)
                is_el = c.find("m:is", NS)
                val = None
                if v is not None:
                    val = v.text
                elif is_el is not None:
                    t = is_el.find(".//{http://schemas.openxmlformats.org/spreadsheetml/2006/main}t")
                    val = t.text if t is not None else None
                if c.get("t") == "s" and val is not None:
                    val = strings[int(val)]
                if col == "B":
                    b_val = val
                elif col == "C":
                    c_val = val
                else:
                    g_val = val
            print(r, "C=", c_val, "G=", (g_val or "")[:24])

        if merges is not None:
            for m in merges:
                ref = m.get("ref")
                if ref and ref.startswith("C10:"):
                    print("merge ref", ref)
            for m in list(merges)[:5]:
                print("merge sample", m.get("ref"))

        # row 10 all cells A-O
        for row_el in sheet_data.findall("m:row", NS):
            if int(row_el.get("r")) != 10:
                continue
            cols = []
            for c in row_el.findall("m:c", NS):
                cols.append(c.get("r"))
            print("row10 cells", cols[:20])
            for c in row_el.findall("m:c", NS):
                ref = c.get("r")
                if ref not in ("B10", "C10", "D10", "E10", "F10", "G10"):
                    continue
                v = c.find("m:v", NS)
                is_el = c.find("m:is", NS)
                val = None
                if v is not None:
                    val = v.text
                elif is_el is not None:
                    t = is_el.find(".//{http://schemas.openxmlformats.org/spreadsheetml/2006/main}t")
                    val = t.text if t is not None else None
                if c.get("t") == "s" and val is not None:
                    val = strings[int(val)]
                print(" ", ref, "=", val)


if __name__ == "__main__":
    main()
