# -*- coding: utf-8 -*-
import os
from xml.etree import ElementTree as ET

A = "{http://schemas.openxmlformats.org/drawingml/2006/main}"
P = "{http://schemas.openxmlformats.org/presentationml/2006/main}"
R = "{http://schemas.openxmlformats.org/officeDocument/2006/relationships}"
EMU = 914400

base = r"d:\new\pmcReport\_tmp_quarterly_ppt\extracted\ppt\slides"
out = r"d:\new\pmcReport\_tmp_quarterly_ppt\slide_texts.txt"


def emu_to_in(v):
    try:
        return float(v) / EMU
    except Exception:
        return 0.0


with open(out, "w", encoding="utf-8") as f:
    for i in range(1, 7):
        path = os.path.join(base, f"slide{i}.xml")
        root = ET.parse(path).getroot()
        f.write(f"\n===== SLIDE {i} =====\n")
        texts = []
        for t in root.iter(A + "t"):
            if t.text and t.text.strip():
                texts.append(t.text.strip())
        f.write("TEXT:\n")
        for t in texts:
            f.write("  | " + t + "\n")
        f.write("SHAPES:\n")
        for sp in root.iter(P + "sp"):
            nv = sp.find(".//" + P + "cNvPr")
            name = nv.get("name") if nv is not None else "?"
            xfrm = sp.find(".//" + A + "xfrm")
            pos = ""
            if xfrm is not None:
                off = xfrm.find(A + "off")
                ext = xfrm.find(A + "ext")
                if off is not None:
                    pos = f"x={emu_to_in(off.get('x')):.2f}in y={emu_to_in(off.get('y')):.2f}in"
                if ext is not None:
                    pos += f" w={emu_to_in(ext.get('cx')):.2f}in h={emu_to_in(ext.get('cy')):.2f}in"
            ts = []
            for t in sp.iter(A + "t"):
                if t.text and t.text.strip():
                    ts.append(t.text.strip())
            joined = " / ".join(ts)[:240]
            if ts:
                f.write(f"  [{name}] {pos} :: {joined}\n")
        for pic in root.iter(P + "pic"):
            nv = pic.find(".//" + P + "cNvPr")
            name = nv.get("name") if nv is not None else "pic"
            blip = pic.find(".//" + A + "blip")
            rid = blip.get(R + "embed") if blip is not None else ""
            xfrm = pic.find(".//" + A + "xfrm")
            pos = ""
            if xfrm is not None:
                off = xfrm.find(A + "off")
                ext = xfrm.find(A + "ext")
                if off is not None:
                    pos = f"x={emu_to_in(off.get('x')):.2f}in y={emu_to_in(off.get('y')):.2f}in"
                if ext is not None:
                    pos += f" w={emu_to_in(ext.get('cx')):.2f}in h={emu_to_in(ext.get('cy')):.2f}in"
            f.write(f"  PIC [{name}] rid={rid} {pos}\n")
        for graphic in root.iter(A + "graphicData"):
            f.write(f"  GRAPHIC uri={graphic.get('uri', '')}\n")

print("wrote", out)
