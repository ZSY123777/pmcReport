"""Keep sheets 1..N (workbook order); fix definedNames + Content_Types."""
import re
import sys
import zipfile
from pathlib import Path


def resolve_target(base: str, target: str) -> str:
    if target.startswith("/"):
        return target.lstrip("/")
    parts = base.rstrip("/").split("/")
    for seg in target.split("/"):
        if seg == "..":
            if parts:
                parts.pop()
        elif seg and seg != ".":
            parts.append(seg)
    return "/".join(parts)


def main() -> None:
    src = Path(sys.argv[1])
    keep = int(sys.argv[2])
    dst = Path(sys.argv[3]) if len(sys.argv) > 3 else src.with_name(src.stem + f"-k{keep}.xlsx")

    with zipfile.ZipFile(src) as z:
        wb = z.read("xl/workbook.xml").decode("utf-8")
        rels = z.read("xl/_rels/workbook.xml.rels").decode("utf-8")
        ct = z.read("[Content_Types].xml").decode("utf-8")
        sheets = re.findall(r'<sheet[^>]+name="([^"]+)"[^>]+r:id="(rId\d+)"', wb)
        keep_list = sheets[:keep]
        keep_rids = {rid for _, rid in keep_list}
        rid_to_target = dict(re.findall(r'Id="(rId\d+)"[^>]*Target="([^"]+)"', rels))

        keep_files = {
            "[Content_Types].xml",
            "_rels/.rels",
            "docProps/core.xml",
            "docProps/app.xml",
            "xl/workbook.xml",
            "xl/_rels/workbook.xml.rels",
            "xl/styles.xml",
            "xl/sharedStrings.xml",
            "xl/theme/theme1.xml",
        }
        for rid in keep_rids:
            tgt = rid_to_target.get(rid)
            if tgt:
                keep_files.add(resolve_target("xl", tgt))

        new_wb = wb
        for name, rid in sheets[keep:]:
            new_wb = re.sub(r'<sheet[^>]+name="' + re.escape(name) + r'"[^>]*/>', "", new_wb)
        new_wb = re.sub(
            r'<definedName[^>]+localSheetId="(\d+)"[^>]*>.*?</definedName>',
            lambda m: "" if int(m.group(1)) >= keep else m.group(0),
            new_wb,
            flags=re.DOTALL,
        )

        new_rels = rels
        for _, rid in sheets[keep:]:
            new_rels = re.sub(r'<Relationship[^>]+Id="' + rid + r'"[^>]*/>', "", new_rels)

        new_ct = ct
        for _, rid in sheets[keep:]:
            tgt = rid_to_target.get(rid)
            if tgt:
                part = "/xl/" + tgt if not tgt.startswith("/") else tgt
                new_ct = re.sub(
                    r'<Override PartName="' + re.escape(part) + r'"[^>]*/>',
                    "",
                    new_ct,
                )

    with zipfile.ZipFile(src) as zin, zipfile.ZipFile(dst, "w", compression=zipfile.ZIP_DEFLATED) as zout:
        for info in zin.infolist():
            if info.filename not in keep_files:
                continue
            data = zin.read(info.filename)
            if info.filename == "xl/workbook.xml":
                data = new_wb.encode("utf-8")
            elif info.filename == "xl/_rels/workbook.xml.rels":
                data = new_rels.encode("utf-8")
            elif info.filename == "[Content_Types].xml":
                data = new_ct.encode("utf-8")
            zout.writestr(info, data)
    print("wrote", dst)


if __name__ == "__main__":
    main()
