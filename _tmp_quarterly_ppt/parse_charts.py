# -*- coding: utf-8 -*-
import os
import re
from xml.etree import ElementTree as ET

C = "{http://schemas.openxmlformats.org/drawingml/2006/chart}"
A = "{http://schemas.openxmlformats.org/drawingml/2006/main}"
base = r"d:\new\pmcReport\_tmp_quarterly_ppt\extracted\ppt\charts"
out = r"d:\new\pmcReport\_tmp_quarterly_ppt\chart_data.txt"

def texts(el):
    return [t.text.strip() for t in el.iter(A + "t") if t.text and t.text.strip()]

with open(out, "w", encoding="utf-8") as f:
    if not os.path.isdir(base):
        f.write("no charts dir\n")
    else:
        for name in sorted(os.listdir(base)):
            if not name.endswith(".xml") or "style" in name or "colors" in name:
                continue
            path = os.path.join(base, name)
            root = ET.parse(path).getroot()
            f.write(f"\n===== {name} =====\n")
            title = root.find(".//" + C + "title")
            if title is not None:
                f.write("TITLE: " + " | ".join(texts(title)) + "\n")
            # series
            for ser in root.iter(C + "ser"):
                tx = ser.find(".//" + C + "tx")
                cat = ser.find(".//" + C + "cat")
                val = ser.find(".//" + C + "val")
                ser_name = " | ".join(texts(tx)) if tx is not None else ""
                # also strRef cached
                cats = []
                vals = []
                if cat is not None:
                    for v in cat.iter(C + "v"):
                        if v.text:
                            cats.append(v.text)
                if val is not None:
                    for v in val.iter(C + "v"):
                        if v.text:
                            vals.append(v.text)
                # numeric cache from numCache
                f.write(f"SERIES name={ser_name}\n")
                f.write(f"  cats={cats}\n")
                f.write(f"  vals={vals}\n")
            # chart type hints
            for tag in ["barChart", "lineChart", "pieChart", "doughnutChart", "areaChart", "ofPieChart"]:
                if root.find(".//" + C + tag) is not None:
                    f.write(f"TYPE: {tag}\n")

print("wrote", out)
