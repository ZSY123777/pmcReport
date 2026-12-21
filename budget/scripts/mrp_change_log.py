# -*- coding: utf-8 -*-
"""向 D:\\mrp\\mrp改动记录.docx 追加改动记录，并统一全文版式。

Agent 约定：改 MRP / 机种产销 / 计划输入相关代码后，收尾前必须调用本脚本（见 .cursor/rules/mrp-change-log-after-edits.mdc）。

用法：
    python budget/scripts/mrp_change_log.py --title "标题" --item "明细1" --item "明细2"
    python budget/scripts/mrp_change_log.py --title "标题" --file items.txt
    python budget/scripts/mrp_change_log.py --normalize-only   # 只规范已有文档，不追加

版式约定（全文统一）：
    文档标题 16pt 加粗；条目标题（日期·标题）12pt 加粗黑色；正文与 bullet 11pt 常规黑色；字体微软雅黑。
"""
import argparse
import datetime
import os
import re

from docx import Document
from docx.shared import Pt, RGBColor
from docx.oxml.ns import qn

DOC_PATH = r"D:\mrp\mrp改动记录.docx"

FONT_CN = "微软雅黑"
RGB_BLACK = RGBColor(0, 0, 0)

SIZE_DOC_TITLE = Pt(16)
SIZE_ENTRY = Pt(12)
SIZE_BODY = Pt(11)

ENTRY_TITLE_RE = re.compile(r"^\d{4}-\d{2}-\d{2}\s+\d{2}:\d{2}\s+·")


def load_doc(path):
    if not os.path.exists(path):
        os.makedirs(os.path.dirname(path), exist_ok=True)
        return Document(), True
    if os.path.getsize(path) == 0:
        return Document(), True
    return Document(path), False


def set_run_font(run, size=SIZE_BODY, bold=False):
    run.font.name = FONT_CN
    run.font.size = size
    run.font.bold = bold
    run.font.color.rgb = RGB_BLACK
    r = run._element
    r_pr = r.get_or_add_rPr()
    r_fonts = r_pr.get_or_add_rFonts()
    r_fonts.set(qn("w:ascii"), FONT_CN)
    r_fonts.set(qn("w:hAnsi"), FONT_CN)
    r_fonts.set(qn("w:eastAsia"), FONT_CN)


def add_doc_header(doc):
    p = doc.add_paragraph()
    p.alignment = 0
    r = p.add_run("MRP 改动记录")
    set_run_font(r, SIZE_DOC_TITLE, True)
    p.paragraph_format.space_after = Pt(8)

    intro = doc.add_paragraph()
    r2 = intro.add_run(
        "本文件记录研发场景 MRP 物料核算相关的全部改动（含菜单、后端、前端、脚本）。"
        "每次改动追加一条，只增不改历史。"
    )
    set_run_font(r2, SIZE_BODY, False)
    intro.paragraph_format.space_after = Pt(12)


def add_entry_title(doc, title_line):
    p = doc.add_paragraph()
    p.style = doc.styles["Normal"]
    p.paragraph_format.space_before = Pt(14)
    p.paragraph_format.space_after = Pt(6)
    r = p.add_run(title_line)
    set_run_font(r, SIZE_ENTRY, True)


def add_note_paragraph(doc, text):
    p = doc.add_paragraph()
    p.style = doc.styles["Normal"]
    p.paragraph_format.space_after = Pt(4)
    r = p.add_run(text)
    set_run_font(r, SIZE_BODY, False)


def add_bullet_item(doc, text):
    p = doc.add_paragraph(style="List Bullet")
    p.paragraph_format.space_after = Pt(2)
    if p.runs:
        for run in list(p.runs):
            p._p.remove(run._r)
    r = p.add_run(text)
    set_run_font(r, SIZE_BODY, False)


def paragraph_kind(paragraph):
    name = paragraph.style.name if paragraph.style else ""
    text = (paragraph.text or "").strip()
    if name == "Title" or text == "MRP 改动记录":
        return "doc_title"
    if name.startswith("Heading"):
        return "entry_title"
    if ENTRY_TITLE_RE.match(text):
        return "entry_title"
    if name == "List Bullet":
        return "bullet"
    return "body"


def normalize_paragraph(paragraph, kind, doc):
    text = (paragraph.text or "").strip()
    if not text:
        return
    if kind == "entry_title":
        paragraph.style = doc.styles["Normal"]
        paragraph.paragraph_format.space_before = Pt(14)
        paragraph.paragraph_format.space_after = Pt(6)
        size, bold = SIZE_ENTRY, True
    elif kind == "doc_title":
        paragraph.style = doc.styles["Normal"]
        paragraph.paragraph_format.space_after = Pt(8)
        size, bold = SIZE_DOC_TITLE, True
    elif kind == "bullet":
        size, bold = SIZE_BODY, False
    else:
        size, bold = SIZE_BODY, False

    if not paragraph.runs:
        r = paragraph.add_run(text)
        set_run_font(r, size, bold)
        return

    for run in paragraph.runs:
        set_run_font(run, size, bold)


def remove_noise_paragraphs(doc):
    """去掉误追加的空标题（如 test-read）。"""
    to_remove = []
    for p in doc.paragraphs:
        t = (p.text or "").strip()
        if t in ("test-read",) or (t.endswith("· test-read")):
            to_remove.append(p._p)
    for el in to_remove:
        parent = el.getparent()
        if parent is not None:
            parent.remove(el)


def normalize_document(doc):
    remove_noise_paragraphs(doc)
    for p in doc.paragraphs:
        kind = paragraph_kind(p)
        normalize_paragraph(p, kind, doc)


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--title", default="")
    ap.add_argument("--file", default="")
    ap.add_argument("--item", action="append", default=[])
    ap.add_argument("--note", default="")
    ap.add_argument(
        "--normalize-only",
        action="store_true",
        help="仅规范已有 Word 版式，不追加新条目",
    )
    args = ap.parse_args()

    if not args.normalize_only and not args.title.strip():
        ap.error("请提供 --title，或使用 --normalize-only")

    doc, fresh = load_doc(DOC_PATH)

    if not args.normalize_only:
        if fresh:
            add_doc_header(doc)

        items = list(args.item)
        if args.file and os.path.exists(args.file):
            with open(args.file, encoding="utf-8") as f:
                items += [ln.strip() for ln in f if ln.strip()]

        now = datetime.datetime.now().strftime("%Y-%m-%d %H:%M")
        add_entry_title(doc, f"{now} · {args.title.strip()}")
        if args.note.strip():
            add_note_paragraph(doc, args.note.strip())
        for it in items:
            if it.strip():
                add_bullet_item(doc, it.strip())

    normalize_document(doc)
    doc.save(DOC_PATH)

    if args.normalize_only:
        print(f"normalized -> {DOC_PATH}")
    else:
        print(f"appended -> {DOC_PATH}")
        print("title:", args.title.strip())


if __name__ == "__main__":
    main()