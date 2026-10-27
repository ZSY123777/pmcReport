# -*- coding: utf-8 -*-
"""复制原 xlsx,仅用正则给 Plan Output 226 个「仅样式无值」的 c 格写入 0,不重写整段 XML"""
import io
import json
import re
import shutil
import zipfile
from pathlib import Path

CELLS = Path(r"C:\Users\eva.zhan\AppData\Local\Temp\pp_fill_cells_all.json")
DOWN = Path(r"C:\Users\eva.zhan\Downloads")
SHEET = "xl/worksheets/sheet4.xml"


def col_letter(n):
    s = ""
    while n:
        n, r = divmod(n - 1, 26)
        s = chr(65 + r) + s
    return s


def pick_src():
    for p in sorted(DOWN.glob("*10.22*.xlsx"), key=lambda x: -x.stat().st_mtime):
        if p.stat().st_size < 10_000_000:
            continue
        if "填0" in p.name:
            continue
        return p
    raise FileNotFoundError("未找到 10.22 原文件")


def patch_empty_style_cell(xml: str, ref: str) -> tuple[str, bool]:
    """只改 <c r="REF" .../> 无子元素的空格,不动公式格"""
    pat = rf'<c r="{re.escape(ref)}"([^>]*)/>'
    m = re.search(pat, xml)
    if not m:
        return xml, False
    attrs = m.group(1)
    if " t=" in attrs or "<f" in attrs:
        return xml, False
    repl = f'<c r="{ref}"{attrs} t="n"><v>0</v></c>'
    return xml[: m.start()] + repl + xml[m.end() :], True


def main():
    cells = json.load(open(CELLS, encoding="utf-8"))
    src = pick_src()
    dst = src.with_name(src.stem + "_填0.xlsx")
    print(f"源: {src.name} ({src.stat().st_size})")
    print(f"目标: {dst.name}")
    print(f"格数: {len(cells)}")

    with zipfile.ZipFile(src, "r") as zin:
        xml = zin.read(SHEET).decode("utf-8")
        head_before = xml[:200]
        patched = 0
        skipped = 0
        for r, c in cells:
            ref = f"{col_letter(c)}{r}"
            xml, ok = patch_empty_style_cell(xml, ref)
            if ok:
                patched += 1
            else:
                skipped += 1
        if xml[:200] != head_before:
            raise RuntimeError("XML 头部被意外修改")
        print(f"已 patch: {patched}, 跳过: {skipped}")

        buf = io.BytesIO()
        with zipfile.ZipFile(buf, "w") as zout:
            for info in zin.infolist():
                data = zin.read(info.filename)
                if info.filename == SHEET:
                    data = xml.encode("utf-8")
                zout.writestr(info, data)

    if dst.exists():
        bad = dst.with_name(dst.stem + "_损坏备份.xlsx")
        shutil.move(dst, bad)
        print(f"旧 _填0 已改名为: {bad.name}")
    dst.write_bytes(buf.getvalue())
    print(f"完成: {dst.name} ({dst.stat().st_size} bytes)")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
