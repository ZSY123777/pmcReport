# -*- coding: utf-8 -*-
"""Extract slide backgrounds / full slide media references for quarterly report."""
import os
import re
import shutil
from xml.etree import ElementTree as ET
from pathlib import Path

A = "{http://schemas.openxmlformats.org/drawingml/2006/main}"
P = "{http://schemas.openxmlformats.org/presentationml/2006/main}"
R = "{http://schemas.openxmlformats.org/officeDocument/2006/relationships}"
PKG_R = "{http://schemas.openxmlformats.org/package/2006/relationships}"

root = Path(r"d:\new\pmcReport\_tmp_quarterly_ppt\extracted\ppt")
out_dir = Path(r"d:\new\pmcReport\_tmp_quarterly_ppt\bg_export")
out_dir.mkdir(parents=True, exist_ok=True)

def read_rels(slide_i):
    rel_path = root / "slides" / "_rels" / f"slide{slide_i}.xml.rels"
    mapping = {}
    tree = ET.parse(rel_path)
    for rel in tree.getroot():
        rid = rel.get("Id")
        target = rel.get("Target")
        typ = rel.get("Type", "")
        mapping[rid] = {"target": target, "type": typ}
    return mapping

def layout_rels(layout_target):
    # ../slideLayouts/slideLayout53.xml -> slideLayouts/_rels/slideLayout53.xml.rels
    name = Path(layout_target).name
    rel_path = root / "slideLayouts" / "_rels" / f"{name}.rels"
    mapping = {}
    if not rel_path.exists():
        return mapping
    tree = ET.parse(rel_path)
    for rel in tree.getroot():
        mapping[rel.get("Id")] = {"target": rel.get("Target"), "type": rel.get("Type", "")}
    return mapping

def resolve_media(target, base):
    # target like ../media/image15.png relative to slides/ or slideLayouts/
    p = (base / target).resolve()
    return p

print("=== slide backgrounds / images ===")
for i in range(1, 7):
    slide = ET.parse(root / "slides" / f"slide{i}.xml").getroot()
    rels = read_rels(i)
    print(f"\n--- slide {i} ---")
    # bg element
    bg = slide.find(P + "cSld/" + P + "bg")
    if bg is not None:
        print(" has <bg>")
        print(ET.tostring(bg, encoding="unicode")[:500])
        blip = bg.find(".//" + A + "blip")
        if blip is not None:
            rid = blip.get(R + "embed")
            print(" bg blip", rid, rels.get(rid))
    else:
        print(" no slide-level <bg> (uses layout/master)")

    # layout
    layout_rid = None
    for rid, info in rels.items():
        if "slideLayout" in info["type"]:
            layout_rid = rid
            lt = info["target"]
            print(" layout", lt)
            lrels = layout_rels(lt)
            layout_xml = root / "slideLayouts" / Path(lt).name
            lroot = ET.parse(layout_xml).getroot()
            lbg = lroot.find(P + "cSld/" + P + "bg")
            if lbg is not None:
                print(" layout has <bg>")
                blip = lbg.find(".//" + A + "blip")
                if blip is not None:
                    brid = blip.get(R + "embed")
                    print(" layout bg blip", brid, lrels.get(brid))
            # master
            for mrid, minfo in lrels.items():
                if "slideMaster" in minfo["type"]:
                    mtarget = minfo["target"]
                    print(" master", mtarget)
                    mname = Path(mtarget).name
                    mrels_path = root / "slideMasters" / "_rels" / f"{mname}.rels"
                    mxml = root / "slideMasters" / mname
                    mroot = ET.parse(mxml).getroot()
                    mbg = mroot.find(P + "cSld/" + P + "bg")
                    if mbg is not None:
                        print(" master has <bg>")
                        print(ET.tostring(mbg, encoding="unicode")[:800])
                        blip = mbg.find(".//" + A + "blip")
                        if blip is not None:
                            brid = blip.get(R + "embed")
                            mrels = {}
                            if mrels_path.exists():
                                for rel in ET.parse(mrels_path).getroot():
                                    mrels[rel.get("Id")] = {"target": rel.get("Target"), "type": rel.get("Type")}
                            print(" master bg blip", brid, mrels.get(brid))

    # all pictures on slide
    for pic in slide.iter(P + "pic"):
        nv = pic.find(".//" + P + "cNvPr")
        name = nv.get("name") if nv is not None else "?"
        blip = pic.find(".//" + A + "blip")
        rid = blip.get(R + "embed") if blip is not None else None
        info = rels.get(rid)
        print(f" pic {name} {rid} -> {info}")

# list media
print("\n=== media files ===")
for f in sorted((root / "media").iterdir()):
    print(f.name, f.stat().st_size)
