"""Keep specific 1-based sheet indices from export; fix workbook/rels/Content_Types/definedNames."""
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
    keep_1based = [int(x) for x in sys.argv[2].split(",")]
    dst = Path(sys.argv[3])
    keep_idx = {i - 1 for i in keep_1based}

    with zipfile.ZipFile(src) as z:
        wb = z.read("xl/workbook.xml").decode("utf-8")
        rels = z.read("xl/_rels/workbook.xml.rels").decode("utf-8")
        ct = z.read("[Content_Types].xml").decode("utf-8")
        sheets = re.findall(r'<sheet name="([^"]+)"[^>]+r:id="(rId\d+)"', wb)
        rid_to_target = dict(re.findall(r'Id="(rId\d+)"[^>]*Target="([^"]+)"', rels))

        keep_rids = {sheets[i][1] for i in keep_idx if i < len(sheets)}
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
        for i, (name, rid) in enumerate(sheets):
            if i not in keep_idx:
                new_wb = re.sub(r'<sheet[^>]+name="' + re.escape(name) + r'"[^>]*/>', "", new_wb)

        # localSheetId is 0-based index in workbook
        def drop_dn(m: re.Match) -> str:
            sid = int(m.group(1))
            return m.group(0) if sid in keep_idx else ""

        new_wb = re.sub(
            r'<definedName[^>]+localSheetId="(\d+)"[^>]*>.*?</definedName>',
            drop_dn,
            new_wb,
            flags=re.DOTALL,
        )

        new_rels = rels
        for i, (_, rid) in enumerate(sheets):
            if i not in keep_idx:
                new_rels = re.sub(r'<Relationship[^>]+Id="' + rid + r'"[^>]*/>', "", new_rels)

        new_ct = ct
        for i, (_, rid) in enumerate(sheets):
            if i in keep_idx:
                continue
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
    kept_names = [sheets[i][0] for i in sorted(keep_idx) if i < len(sheets)]
    print("wrote", dst, "sheets", kept_names)


if __name__ == "__main__":
    main()
