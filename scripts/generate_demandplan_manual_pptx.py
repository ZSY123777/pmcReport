# -*- coding: utf-8 -*-
"""
Demand Plan（/demandPlan）用户手册 PPTX 生成器
- 流程图与页面真实逻辑一致（查询并行加载、项目操作分支、公式与光学→模块联动、导出依赖模板）
- 幻灯片尽量铺满：大标题区 + 自适应铺满配图区 + 底部说明条
"""
from __future__ import annotations

import os
import platform
from pathlib import Path

from pptx import Presentation
from pptx.util import Inches, Pt
from pptx.enum.text import PP_ALIGN, MSO_ANCHOR
from pptx.enum.shapes import MSO_SHAPE
from pptx.dml.color import RGBColor

# 固定总页数（封面 + 目录 + 正文）；改幻灯片数量时请同步修改
TOTAL_SLIDES = 17

try:
    from PIL import Image, ImageDraw, ImageFont
except ImportError:
    Image = None  # type: ignore

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / ("DemandPlan" + "\u7528\u6237\u64cd\u4f5c\u624b\u518c.pptx")
ASSETS_DIR = ROOT / "manual_assets" / "demandplan"

# 流程图画布：宽屏，插入 PPT 后易铺满
FC_W, FC_H = 1600, 900

C_BG = (248, 250, 252)
C_BORDER = (148, 163, 184)
C_TITLE = (15, 76, 129)
C_BTN_PRIMARY = (37, 99, 235)
C_BTN_SUCCESS = (22, 163, 74)
C_BTN_TEAL = (14, 165, 164)
C_BTN_INFO = (71, 85, 105)
C_ACCENT = (254, 243, 199)
C_FORMULA = (214, 240, 255)
C_MANUAL = (255, 247, 214)
C_WARN = (234, 179, 8)
C_DANGER = (220, 38, 38)
C_FLOW_LINE = (100, 116, 139)
C_NOTE_BG = (241, 245, 249)


def _load_cn_font(size: int) -> ImageFont.FreeTypeFont | ImageFont.ImageFont:
    if platform.system() == "Windows":
        windir = os.environ.get("WINDIR", r"C:\Windows")
        for name in ("msyh.ttc", "msyhbd.ttc", "simhei.ttf"):
            p = Path(windir) / "Fonts" / name
            if p.is_file():
                try:
                    return ImageFont.truetype(str(p), size)
                except OSError:
                    continue
    return ImageFont.load_default()


def _rounded_rect(draw: ImageDraw.ImageDraw, box, fill, outline, radius=10):
    x0, y0, x1, y1 = box
    draw.rounded_rectangle([x0, y0, x1, y1], radius=radius, fill=fill, outline=outline, width=2)


def _arrow_down(draw: ImageDraw.ImageDraw, cx: int, y0: int, y1: int, color=C_FLOW_LINE):
    draw.line([(cx, y0), (cx, y1 - 8)], fill=color, width=3)
    # 箭头三角
    draw.polygon([(cx, y1), (cx - 8, y1 - 12), (cx + 8, y1 - 12)], fill=color)


def _arrow_right(draw: ImageDraw.ImageDraw, x0: int, x1: int, cy: int, color=C_FLOW_LINE):
    draw.line([(x0, cy), (x1 - 10, cy)], fill=color, width=3)
    draw.polygon([(x1, cy), (x1 - 12, cy - 7), (x1 - 12, cy + 7)], fill=color)


def _shadow_round_rect(draw: ImageDraw.ImageDraw, box, fill, outline, radius=12):
    """轻微阴影 + 圆角框，流程图更立体。"""
    x0, y0, x1, y1 = box
    draw.rounded_rectangle([x0 + 5, y0 + 5, x1 + 5, y1 + 5], radius=radius, fill=(230, 232, 236), outline=None)
    _rounded_rect(draw, (x0, y0, x1, y1), fill, outline, radius)


def build_manual_figures() -> dict[str, Path]:
    if Image is None:
        return {}
    ASSETS_DIR.mkdir(parents=True, exist_ok=True)
    f = _load_cn_font(22)
    f18 = _load_cn_font(18)
    f15 = _load_cn_font(15)
    f14 = _load_cn_font(14)
    f13 = _load_cn_font(13)
    f12 = _load_cn_font(12)
    out: dict[str, Path] = {}

    def save(name: str, im: Image.Image) -> None:
        p = ASSETS_DIR / name
        im.save(p, "PNG")
        out[name] = p

    # ---------- 真实流程图 A：查询时加载什么（与 handleQueryClick 一致）----------
    im = Image.new("RGB", (FC_W, FC_H), (255, 255, 255))
    d = ImageDraw.Draw(im)
    _rounded_rect(d, (24, 20, FC_W - 24, 100), C_NOTE_BG, C_BORDER, 12)
    d.text((48, 38), "流程图 A（真实逻辑）：点击「查询」后系统并行加载以下内容", fill=C_TITLE, font=f)
    d.text((48, 68), "对应前端：选择年份后执行查询；并会清空各 Tab 表头筛选，分页回到第 1 页。", fill=(71, 85, 105), font=f13)

    bx, by, bw, bh = FC_W // 2 - 420, 130, 360, 70
    boxes_a = [
        ("① 加载当年投产明细等主数据", (219, 234, 254)),
        ("② 加载 Beta~Ramp 项目列表", (233, 213, 255)),
        ("③ 加载良率数据", (209, 250, 229)),
        ("④ 加载最新可用「导出模板」信息", (254, 243, 199)),
    ]
    cx = FC_W // 2
    y = 140
    _shadow_round_rect(d, (cx - 380, y, cx + 380, y + 62), C_BTN_PRIMARY, C_BTN_PRIMARY, 10)
    d.text((cx - 200, y + 16), "用户：选择年份 → 点击「查询」", fill=(255, 255, 255), font=f18)
    y += 78
    _arrow_down(d, cx, y - 8, y + 18)
    y += 22
    for i, (txt, col) in enumerate(boxes_a):
        x0 = 120 + (i % 2) * 720
        y0 = y + (i // 2) * 100
        _shadow_round_rect(d, (x0, y0, x0 + 640, y0 + 72), col, C_BORDER, 8)
        d.text((x0 + 20, y0 + 22), txt, fill=(30, 41, 59), font=f15)
    d.text((120, y + 230), "上述四步为并行请求，全部完成后提示「查询完成」。若未选年份，会先提示「请先选择年份」。", fill=(71, 85, 105), font=f13)
    y2 = y + 260
    _rounded_rect(d, (120, y2, FC_W - 120, y2 + 110), (236, 253, 245), C_BORDER, 10)
    d.text((140, y2 + 18), "之后您可以：切换 Tab、使用切片器、点击表头排序/筛选、或点「导入数据」进入项目操作。", fill=(22, 101, 52), font=f15)
    d.text((140, y2 + 52), "说明：每个 Tab 的排序状态独立保存；切换年份后务必重新查询，避免看到旧年数据。", fill=(22, 101, 52), font=f13)
    save("flow_A_query_load.png", im)

    # ---------- 流程图 B：导入数据 → 项目操作分支 ----------
    im = Image.new("RGB", (FC_W, FC_H), (255, 255, 255))
    d = ImageDraw.Draw(im)
    _rounded_rect(d, (24, 20, FC_W - 24, 88), C_NOTE_BG, C_BORDER, 12)
    d.text((48, 38), "流程图 B（真实入口）：顶部「导入数据」→ 对话框「项目操作」", fill=C_TITLE, font=f)

    cx = FC_W // 2
    y = 110
    _shadow_round_rect(d, (cx - 200, y, cx + 200, y + 58), C_BTN_SUCCESS, C_BTN_SUCCESS, 10)
    d.text((cx - 72, y + 16), "导入数据", fill=(255, 255, 255), font=f18)
    y += 70
    _arrow_down(d, cx, y - 6, y + 16)
    y += 22
    _rounded_rect(d, (cx - 320, y, cx + 320, y + 52), (255, 255, 255), C_BORDER, 10)
    d.text((cx - 280, y + 14), "弹窗：项目需求（左） | 良率（右）", fill=(51, 65, 85), font=f15)
    y += 70

    branches = [
        (80, "导入项目", "大表粘贴/编辑 → 合并、去空（仅导入模式，各限一次）→ 确认导入数据", C_BTN_SUCCESS),
        (80, "变更项目", "大表 +「显示已修改的数据行」→ 表头漏斗筛选 → 确认变更", C_WARN),
        (430, "变更数据", "仅周列可编辑 → 失焦即重算 Plan Output 公式 + 光学→模块联动", C_BTN_PRIMARY),
        (430, "删除项目", "勾选项目 → 确认删除（高风险）", C_DANGER),
        (780, "指定 Beta~Ramp", "勾选行 → 确认保存", C_BTN_TEAL),
        (780, "良率管理", "删除全部 / 增加数据 → 保存后建议回主界面点「查询」刷新", C_BTN_INFO),
    ]
    for x0, title, desc, color in branches:
        _shadow_round_rect(d, (x0, y, x0 + 360, y + 200), (255, 255, 255), C_BORDER, 10)
        _rounded_rect(d, (x0 + 10, y + 10, x0 + 350, y + 44), color, color, 6)
        d.text((x0 + 90, y + 18), title, fill=(255, 255, 255), font=f15)
        d.text((x0 + 14, y + 58), desc, fill=(51, 65, 85), font=f12)
    d.text((80, y + 220), "点弹窗「关闭」：仅关闭本面板，不自动保存子窗口内未提交操作。", fill=(100, 116, 139), font=f13)
    save("flow_B_project_ops.png", im)

    # ---------- 流程图 C：Plan Output 公式 + 光学→模块（与前端 applyPlanOutputFormula* 一致）----------
    im = Image.new("RGB", (FC_W, FC_H), (255, 255, 255))
    d = ImageDraw.Draw(im)
    _rounded_rect(d, (24, 20, FC_W - 24, 100), C_NOTE_BG, C_BORDER, 12)
    d.text((48, 32), "流程图 C（真实计算顺序）：周列变更后触发的公式与联动", fill=C_TITLE, font=f)
    d.text((48, 62), "同一「项目组」内：Plan Input / Real Input / Plan Output 行 + 制程周期 + 良率表参与计算。", fill=(71, 85, 105), font=f13)

    y = 130
    _rounded_rect(d, (80, y, FC_W - 80, y + 100), C_FORMULA, C_BORDER, 10)
    d.text((100, y + 12), "步骤 1：applyPlanOutputFormulaForRows / 按年全量重算", fill=(30, 58, 138), font=f15)
    d.text(
        (100, y + 42),
        "按「制程周期」偏移取 Real/Plan Input 源周 → 乘良率（若有）→ 写入 Plan Output 周列；仅「手填」格保留，其余覆盖为公式值（浅蓝）。",
        fill=(30, 41, 59),
        font=f12,
    )
    y += 120
    _arrow_down(d, FC_W // 2, y - 10, y + 12)
    y += 18
    _rounded_rect(d, (80, y, FC_W - 80, y + 120), (224, 242, 254), C_BORDER, 10)
    d.text((100, y + 12), "步骤 2：syncOpticalPlanOutputToModulePlanInput（业务联动）", fill=(30, 58, 138), font=f15)
    d.text(
        (100, y + 44),
        "条件：源行 = 厂区 1000 + 线别 Lab + 制程「光学」+ Item「Plan Output」；目标行 = 同键 + 制程「模块」+ Item「Plan Input」。",
        fill=(30, 41, 59),
        font=f12,
    )
    d.text(
        (100, y + 74),
        "匹配键：PC、产品组、PM、项目名称、项目代码（比较时忽略大小写与多余空格）。目标格若为手填则不覆盖；否则同步周列并标记为公式（浅蓝）。",
        fill=(30, 41, 59),
        font=f12,
    )
    y += 140
    _rounded_rect(d, (80, y, FC_W - 80, y + 70), (236, 253, 245), C_BORDER, 10)
    d.text((100, y + 22), "变更数据弹窗：只能改周列；粘贴仅写入周列；编辑结束即触发上述整链重算。", fill=(22, 101, 52), font=f13)
    save("flow_C_formula_sync.png", im)

    # ---------- 流程图 D：导出 Excel（依赖模板 + 当前 Tab 可见数据）----------
    im = Image.new("RGB", (FC_W, FC_H), (255, 255, 255))
    d = ImageDraw.Draw(im)
    _rounded_rect(d, (24, 20, FC_W - 24, 88), C_NOTE_BG, C_BORDER, 12)
    d.text((48, 40), "流程图 D（真实导出）：样式来自已上传模板；内容为当前 Tab 筛选后的表", fill=C_TITLE, font=f)

    steps = [
        ("1. 上传模板", "在「上传模板」对话框选择文件；同分类多次上传时，通常以最新一条作为导出所用模板。", C_BTN_TEAL),
        ("2.（可选）导出模板", "下载当前模板备份，便于核对 sheet 结构。", C_BTN_INFO),
        ("3. 主界面选 Tab", "如「投产汇总-周」「项目投产汇总-月度」等；导出只带当前 Tab 对应 sheet 逻辑。", C_WARN),
        ("4. 切片器 + 表头筛选", "结果集 = 当前可见行；空筛选则导出全部已加载行。", C_ACCENT),
        ("5. 点「导出数据」", "生成 Excel；若某 sheet 无模板或需强制写表头，由后端按规则补全。", C_BTN_PRIMARY),
    ]
    y = 120
    for txt, sub, col in steps:
        _rounded_rect(d, (100, y, FC_W - 100, y + 110), (255, 255, 255), C_BORDER, 12)
        _rounded_rect(d, (120, y + 12, 260, y + 48), col, col, 8)
        d.text((140, y + 22), txt, fill=(255, 255, 255), font=f15)
        d.text((280, y + 20), sub, fill=(51, 65, 85), font=f13)
        y += 128
    save("flow_D_export.png", im)

    # ---------- 界面示意图（加宽加高以便铺满）----------
    def ui_topbar():
        im2 = Image.new("RGB", (1600, 280), C_BG)
        d2 = ImageDraw.Draw(im2)
        d2.text((24, 16), "界面示意：顶部工具栏（与线上一致）", fill=C_TITLE, font=f18)
        y = 70
        _rounded_rect(d2, (24, y, 240, y + 52), (255, 255, 255), C_BORDER, 8)
        d2.text((40, y + 14), "年份   2026 ▼", fill=(51, 65, 85), font=f15)
        x = 270
        for lab, c in [("查询", C_BTN_PRIMARY), ("导入数据", C_BTN_SUCCESS), ("上传模板", C_BTN_TEAL), ("导出数据", C_BTN_INFO)]:
            _rounded_rect(d2, (x, y, x + 140, y + 52), c, c, 8)
            d2.text((x + 36, y + 15), lab, fill=(255, 255, 255), font=f15)
            x += 158
        d2.text((24, y + 64), "必须先选年份再查询；查询成功后才能认为数据与良率、模板信息为最新。", fill=(100, 116, 139), font=f13)
        return im2

    save("ui_topbar.png", ui_topbar())

    def ui_tabs():
        im2 = Image.new("RGB", (1600, 200), C_BG)
        d2 = ImageDraw.Draw(im2)
        d2.text((24, 12), "界面示意：六个 Tab 名称（与 el-tab-pane 一致）", fill=C_TITLE, font=f18)
        tabs = ["投产明细", "Beta~Ramp 项目", "投产汇总-周", "项目投产汇总-月度", "总结", "良率"]
        x = 24
        y = 58
        for i, t in enumerate(tabs):
            act = i == 0
            bg = C_BTN_PRIMARY if act else (241, 245, 249)
            fg = (255, 255, 255) if act else (71, 85, 105)
            _rounded_rect(d2, (x, y, x + 248, y + 48), bg, C_BORDER if not act else C_BTN_PRIMARY, 8)
            d2.text((x + 16, y + 12), t, fill=fg, font=f13)
            x += 260
        return im2

    save("ui_tabs.png", ui_tabs())

    def ui_slicer():
        im2 = Image.new("RGB", (1600, 340), C_BG)
        d2 = ImageDraw.Draw(im2)
        d2.text((24, 10), "界面示意：切片器（随 Tab 变化字段；点击选项筛选，✕ 清除本组）", fill=C_TITLE, font=f18)
        groups = [("PC", ["A", "B"]), ("厂区", ["1000"]), ("制程", ["光学", "模块"])]
        x = 40
        y = 56
        for title, opts in groups:
            _rounded_rect(d2, (x, y, x + 480, y + 260), (255, 255, 255), C_BORDER, 10)
            d2.text((x + 16, y + 12), title + "    ✕", fill=(71, 85, 105), font=f15)
            oy = y + 50
            for j, op in enumerate(opts):
                _rounded_rect(d2, (x + 16, oy, x + 200, oy + 38), C_ACCENT if j == 0 else (243, 244, 246), C_BORDER, 6)
                d2.text((x + 28, oy + 8), op, fill=(51, 65, 85), font=f13)
                oy += 48
            x += 510
        return im2

    save("ui_slicer.png", ui_slicer())

    def ui_header():
        im2 = Image.new("RGB", (1600, 220), C_BG)
        d2 = ImageDraw.Draw(im2)
        f17 = _load_cn_font(17)
        d2.text((24, 10), "界面示意：表头 = 列名 + 自定义排序（点标题三次：升→降→取消）+ 漏斗筛选", fill=C_TITLE, font=f17)
        _rounded_rect(d2, (24, 48, 1560, 190), (183, 222, 232), C_BORDER, 10)
        cols = ["序号", "项目名称", "制程", "Item", "1/1", "1/8"]
        x = 48
        y = 88
        for c in cols:
            d2.text((x, y), c + "  ▲▼", fill=(30, 41, 59), font=f15)
            _rounded_rect(d2, (x + 118, y - 2, x + 148, y + 22), (226, 232, 240), C_BORDER, 4)
            d2.text((x + 124, y), "▾", fill=(71, 85, 105), font=f12)
            x += 240
        d2.text((48, 148), "勿点漏斗当作排序：排序只点列名字区域；漏斗内可搜索、勾选、全选、清空。", fill=(71, 85, 105), font=f12)
        return im2

    save("ui_header.png", ui_header())

    def ui_project_ops():
        im2 = Image.new("RGB", (1600, 420), C_BG)
        d2 = ImageDraw.Draw(im2)
        d2.text((24, 12), "界面示意：项目操作面板按钮布局", fill=C_TITLE, font=f18)
        _rounded_rect(d2, (24, 52, 1560, 400), (255, 255, 255), C_BORDER, 12)
        d2.text((60, 72), "项目需求", fill=(51, 65, 85), font=f15)
        d2.text((820, 72), "良率", fill=(51, 65, 85), font=f15)
        btns = [
            (60, 110, 320, 60, "导入项目", C_BTN_SUCCESS),
            (400, 110, 320, 60, "变更项目", C_WARN),
            (60, 190, 320, 60, "变更数据", C_BTN_PRIMARY),
            (400, 190, 320, 60, "删除项目", C_DANGER),
            (60, 270, 320, 60, "指定Beta~Ramp", C_BTN_TEAL),
            (820, 110, 320, 60, "良率管理", C_BTN_INFO),
        ]
        for x, y, w, h, lab, c in btns:
            _rounded_rect(d2, (x, y, x + w, y + h), c, c, 10)
            d2.text((x + 100, y + 18), lab, fill=(255, 255, 255), font=f15)
        return im2

    save("ui_project_ops.png", ui_project_ops())

    def ui_change_legend():
        im2 = Image.new("RGB", (1600, 300), C_BG)
        d2 = ImageDraw.Draw(im2)
        d2.text((24, 12), "界面示意：变更数据 / 投产明细 周列底色（与页面图例一致）", fill=C_TITLE, font=f18)
        rows = [
            ("手填（Plan Output 等需保护的输入）", C_MANUAL),
            ("公式生成（含光学→模块联动写入的非手填格）", C_FORMULA),
            ("空白 / Plan Input 行底色", (232, 245, 233)),
        ]
        y = 70
        for txt, bg in rows:
            _rounded_rect(d2, (40, y, 1520, y + 56), bg, C_BORDER, 8)
            d2.text((60, y + 16), txt, fill=(51, 65, 85), font=f14)
            y += 72
        return im2

    save("ui_change_legend.png", ui_change_legend())

    return out


def _ppt_add_picture_fit(slide, path: Path, left: float, top: float, max_w: float, max_h: float) -> tuple[float, float]:
    """按比例放入矩形，水平居中；返回实际宽高（英寸）。"""
    if Image is None or not path.is_file():
        return (0.0, 0.0)
    im = Image.open(path)
    pw, ph = im.size
    ar = ph / float(pw)
    w_in = max_w
    h_in = w_in * ar
    if h_in > max_h:
        h_in = max_h
        w_in = h_in / ar
    left_c = left + (max_w - w_in) / 2.0
    slide.shapes.add_picture(str(path), Inches(left_c), Inches(top), width=Inches(w_in))
    return (w_in, h_in)


def _stamp_title_bar_on_slide(
    slide,
    title: str,
    subtitle: str | None = None,
    page_num: int | None = None,
    total_pages: int = TOTAL_SLIDES,
) -> float:
    """
    在已有幻灯片上绘制顶部通栏标题（用于目录页等需在底层先放链接、最后压标题的场景）。
    返回正文区起始 top（英寸）。
    """
    bar = slide.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(0), Inches(0), Inches(10), Inches(1.12))
    bar.fill.solid()
    bar.fill.fore_color.rgb = RGBColor(0x0F, 0x4C, 0x81)
    bar.line.fill.background()
    if page_num is not None:
        pn = slide.shapes.add_textbox(Inches(7.75), Inches(0.32), Inches(2.15), Inches(0.5))
        pr = pn.text_frame.paragraphs[0]
        pr.text = f"第 {page_num} / {total_pages} 页"
        pr.font.size = Pt(12)
        pr.font.bold = True
        pr.font.color.rgb = RGBColor(255, 255, 255)
        pr.alignment = PP_ALIGN.RIGHT
    title_width = 7.35 if page_num is not None else 9.2
    tb = slide.shapes.add_textbox(Inches(0.38), Inches(0.2), Inches(title_width), Inches(0.78))
    tfp = tb.text_frame
    tfp.word_wrap = True
    tfp.paragraphs[0].text = title
    tfp.paragraphs[0].font.size = Pt(24)
    tfp.paragraphs[0].font.bold = True
    tfp.paragraphs[0].font.color.rgb = RGBColor(255, 255, 255)
    body_top = 1.22
    if subtitle:
        sb = slide.shapes.add_textbox(Inches(0.35), Inches(1.16), Inches(9.3), Inches(0.42))
        sp = sb.text_frame.paragraphs[0]
        sp.text = subtitle
        sp.font.size = Pt(11)
        sp.font.color.rgb = RGBColor(0x45, 0x45, 0x45)
        body_top = 1.58
    return body_top


def add_slide_title_bar(
    prs: Presentation,
    title: str,
    subtitle: str | None = None,
    page_num: int | None = None,
    total_pages: int = TOTAL_SLIDES,
) -> tuple:
    """
    新建一页：深蓝色通栏 + 白色大标题 + 可选副标题 + 右上角页码。
    返回 (slide, body_top_inches)。
    """
    slide = prs.slides.add_slide(prs.slide_layouts[6])
    body_top = _stamp_title_bar_on_slide(slide, title, subtitle, page_num, total_pages)
    return slide, body_top


def add_slide_full_flow(
    prs: Presentation,
    title: str,
    subtitle: str,
    image_path: Path | None,
    footnote: str | None = None,
    page_num: int = 3,
):
    """单页：标题 + 大图铺满中部 + 底部注释。"""
    slide, top = add_slide_title_bar(prs, title, subtitle, page_num=page_num)
    max_w, max_h = 9.6, 7.45 - top - (0.55 if footnote else 0.12)
    if image_path and image_path.is_file():
        _ppt_add_picture_fit(slide, image_path, 0.2, top, max_w, max_h)
    if footnote:
        fb = slide.shapes.add_textbox(Inches(0.2), Inches(7.0), Inches(9.6), Inches(0.42))
        fp = fb.text_frame.paragraphs[0]
        fp.text = footnote
        fp.font.size = Pt(9)
        fp.font.color.rgb = RGBColor(0x75, 0x75, 0x75)


def add_slide_text_block(
    prs: Presentation,
    title: str,
    subtitle: str | None,
    paragraphs: list[str],
    image_path: Path | None = None,
    text_left_ratio: float = 0.38,
    page_num: int = 7,
):
    """左侧详细文字 + 右侧大图铺满（铺满页）。"""
    slide, top = add_slide_title_bar(prs, title, subtitle, page_num=page_num)
    left_w = 9.6 * text_left_ratio
    right_left = 0.2 + left_w + 0.08
    right_w = 9.6 - left_w - 0.08
    tb = slide.shapes.add_textbox(Inches(0.2), Inches(top), Inches(left_w), Inches(7.45 - top - 0.15))
    tf = tb.text_frame
    tf.word_wrap = True
    for i, para in enumerate(paragraphs):
        p = tf.paragraphs[0] if i == 0 else tf.add_paragraph()
        p.text = para
        p.font.size = Pt(10.5)
        p.font.color.rgb = RGBColor(0x22, 0x22, 0x22)
        p.space_before = Pt(2)
        p.line_spacing = 1.08
    if image_path and image_path.is_file():
        _ppt_add_picture_fit(slide, image_path, right_left, top, right_w, 7.45 - top - 0.12)


def add_slide_text_only(
    prs: Presentation,
    title: str,
    paragraphs: list[str],
    font_pt: float = 11.0,
    page_num: int = 13,
):
    slide, top = add_slide_title_bar(prs, title, None, page_num=page_num)
    tb = slide.shapes.add_textbox(Inches(0.25), Inches(top), Inches(9.5), Inches(7.4 - top))
    tf = tb.text_frame
    tf.word_wrap = True
    for i, para in enumerate(paragraphs):
        p = tf.paragraphs[0] if i == 0 else tf.add_paragraph()
        p.text = para
        p.font.size = Pt(font_pt)
        p.line_spacing = 1.12


# 目录可点击条目（15 节），顺序与 main() 中加幻灯片顺序一致；目标 slide 索引 = 下标 + 2
TOC_LINK_LABELS = [
    "操作步骤：查询后加载了什么",
    "操作步骤：点「导入数据」后怎么走",
    "操作步骤：改周数据后如何计算",
    "操作步骤：如何导出 Excel",
    "操作步骤：顶部按钮怎么用",
    "操作步骤：六个 Tab 怎么切换",
    "操作步骤：切片器怎么用",
    "操作步骤：表头排序和筛选",
    "操作步骤：项目操作里各按钮",
    "操作步骤：单元格颜色怎么看",
    "操作步骤：变更数据弹窗",
    "操作步骤：导入 / 变更项目",
    "操作步骤：良率与明细刷新",
    "操作步骤：分页和导出范围",
    "操作步骤：常见问题",
]


def fill_toc_slide_with_links(prs: Presentation, toc_slide_index: int = 1) -> None:
    """
    在占位目录页上添加：双列可点击圆角卡片（内部超链接跳转）+ 底部提示 + 最顶层通栏标题。
    必须先插入空占位页且已追加全部正文页，使 prs.slides[i+2] 存在。
    """
    slide = prs.slides[toc_slide_index]
    left_x = Inches(0.26)
    right_x = Inches(5.06)
    w = Inches(4.66)
    h = Inches(0.295)
    gap = Inches(0.036)
    start_top = Inches(1.28)

    for i, label in enumerate(TOC_LINK_LABELS):
        target_idx = i + 2
        if target_idx >= len(prs.slides):
            raise RuntimeError(f"TOC target slide index {target_idx} out of range")
        is_left = i < 8
        row = i if is_left else i - 8
        lx = left_x if is_left else right_x
        top = start_top + row * (h + gap)
        shp = slide.shapes.add_shape(MSO_SHAPE.ROUNDED_RECTANGLE, lx, top, w, h)
        try:
            shp.adjustments[0] = 0.12
        except (AttributeError, IndexError):
            pass
        shp.fill.solid()
        shp.fill.fore_color.rgb = RGBColor(248, 250, 252)
        shp.line.color.rgb = RGBColor(37, 99, 235)
        shp.line.width = Pt(1.0)
        tf = shp.text_frame
        tf.word_wrap = True
        tf.margin_left = Inches(0.06)
        tf.margin_right = Inches(0.06)
        tf.margin_top = Inches(0.02)
        tf.vertical_anchor = MSO_ANCHOR.MIDDLE
        p = tf.paragraphs[0]
        p.text = label
        p.font.size = Pt(9.5)
        p.font.bold = True
        p.font.color.rgb = RGBColor(30, 64, 175)
        p.font.underline = True
        shp.click_action.target_slide = prs.slides[target_idx]

    hint = slide.shapes.add_textbox(Inches(0.28), Inches(6.88), Inches(9.44), Inches(0.52))
    hp = hint.text_frame.paragraphs[0]
    hp.text = (
        "提示：请按 F5 进入「幻灯片放映」后单击条目跳转；"
        "在编辑视图中可按住 Ctrl 再单击尝试跟踪链接（取决于 Office 版本）。"
    )
    hp.font.size = Pt(9)
    hp.font.color.rgb = RGBColor(0x64, 0x64, 0x64)

    _stamp_title_bar_on_slide(
        slide,
        "目　录（可点击跳转）",
        "下一页起为分步操作说明；放映时单击条目跳转。",
        page_num=2,
    )


def add_cover_slide(prs: Presentation):
    """封面：通栏标题 + 居中主标题 + 说明文字 + 页码。"""
    slide = prs.slides.add_slide(prs.slide_layouts[6])
    bar = slide.shapes.add_shape(MSO_SHAPE.RECTANGLE, Inches(0), Inches(0), Inches(10), Inches(1.12))
    bar.fill.solid()
    bar.fill.fore_color.rgb = RGBColor(0x0F, 0x4C, 0x81)
    bar.line.fill.background()
    pn = slide.shapes.add_textbox(Inches(7.75), Inches(0.32), Inches(2.15), Inches(0.5))
    pr = pn.text_frame.paragraphs[0]
    pr.text = f"第 1 / {TOTAL_SLIDES} 页"
    pr.font.size = Pt(12)
    pr.font.bold = True
    pr.font.color.rgb = RGBColor(255, 255, 255)
    pr.alignment = PP_ALIGN.RIGHT
    ht = slide.shapes.add_textbox(Inches(0.38), Inches(0.22), Inches(7.35), Inches(0.72))
    hp = ht.text_frame.paragraphs[0]
    hp.text = "封面 · 需求计划用户操作手册"
    hp.font.size = Pt(22)
    hp.font.bold = True
    hp.font.color.rgb = RGBColor(255, 255, 255)

    tx = slide.shapes.add_textbox(Inches(0.6), Inches(1.85), Inches(8.8), Inches(4.2))
    tf = tx.text_frame
    tf.word_wrap = True
    p = tf.paragraphs[0]
    p.text = "需求计划"
    p.font.size = Pt(40)
    p.font.bold = True
    p.font.color.rgb = RGBColor(0x0F, 0x4C, 0x81)
    p.alignment = PP_ALIGN.CENTER
    p2 = tf.add_paragraph()
    p2.text = "Demand Plan"
    p2.font.size = Pt(22)
    p2.font.color.rgb = RGBColor(0x64, 0x64, 0x64)
    p2.alignment = PP_ALIGN.CENTER
    for line, sz in [
        ("操作步骤说明", 18),
        ("按 1、2、3、4… 顺序写，照着做即可。", 13),
        ("页面地址：/demandPlan", 13),
        ("下一页是目录，可点击跳到对应步骤。", 12),
    ]:
        px = tf.add_paragraph()
        px.text = line
        px.font.size = Pt(sz)
        px.font.color.rgb = RGBColor(0x45, 0x45, 0x45)
        px.alignment = PP_ALIGN.CENTER


def main() -> None:
    assets = build_manual_figures()
    if not assets:
        print("需要 Pillow：pip install Pillow")

    prs = Presentation()
    prs.slide_width = Inches(10)
    prs.slide_height = Inches(7.5)

    def f(name: str) -> Path | None:
        p = assets.get(name)
        return p if p and p.is_file() else None

    add_cover_slide(prs)
    # 第 2 页为目录占位（稍后填充可点击链接，须先于正文插入以固定页序）
    prs.slides.add_slide(prs.slide_layouts[6])

    # ----- 流程示意（第 3～6 页）：配图 + 分步说明 -----
    add_slide_full_flow(
        prs,
        "操作步骤：查询后加载了什么",
        "1、先选年份。2、点「查询」。3、等提示「查询完成」。4、再去看表或换 Tab。",
        f("flow_A_query_load.png"),
        "说明：点查询后，表头筛选会清空，分页会回到第 1 页。",
        page_num=3,
    )
    add_slide_full_flow(
        prs,
        "操作步骤：点「导入数据」后怎么走",
        "1、点顶部「导入数据」。2、在弹出面板里选要办的事。3、在各自窗口里点确定保存。4、点「关闭」只关面板，不替你保存子窗口里的修改。",
        f("flow_B_project_ops.png"),
        "说明：变更数据里只能改周列；导入/变更项目里改项目信息。",
        page_num=4,
    )
    add_slide_full_flow(
        prs,
        "操作步骤：改周数据后如何计算",
        "1、改的是周列里的数。2、系统先按规则算 Plan Output。3、再按规则把光学结果同步到模块（手填格不动）。4、浅蓝一般为公式结果。",
        f("flow_C_formula_sync.png"),
        "说明：具体规则以页面计算为准。",
        page_num=5,
    )
    add_slide_full_flow(
        prs,
        "操作步骤：如何导出 Excel",
        "1、先上传模板（需要时）。2、回到主界面，打开要导出的 Tab。3、用切片器、表头筛出要导出的范围。4、点「导出数据」。",
        f("flow_D_export.png"),
        "说明：导出的是当前 Tab、当前筛选下能看见的行。",
        page_num=6,
    )

    # ----- 界面操作（第 7～12 页）-----
    add_slide_text_block(
        prs,
        "操作步骤：顶部按钮怎么用",
        "先看按钮位置，再按顺序操作。",
        [
            "1、点「年份」框，选好年份。",
            "2、点「查询」，等到出现「查询完成」。",
            "3、需要改项目或周数据时，点「导入数据」进下一步面板。",
            "4、要导出 Excel 时，先确认已上传模板（若系统要求），再点「导出数据」。",
            "5、需要换导出样式时，点「上传模板」，可在同一窗口里「导出模板」备份。",
        ],
        f("ui_topbar.png"),
        0.36,
        page_num=7,
    )

    add_slide_text_block(
        prs,
        "操作步骤：六个 Tab 怎么切换",
        "用鼠标点 Tab 名称即可切换视图。",
        [
            "1、在页签一行里，点「投产明细」「Beta~Ramp」等名称。",
            "2、当前选中的 Tab 会高亮。",
            "3、换 Tab 后，下面的切片器和表格内容会一起变。",
            "4、每个 Tab 里的排序互不影响，各记各的。",
        ],
        f("ui_tabs.png"),
        0.34,
        page_num=8,
    )

    add_slide_text_block(
        prs,
        "操作步骤：切片器怎么用",
        "用来快速缩小表格里显示的范围。",
        [
            "1、在表格上方找到彩色按钮组（如 PC、厂区等）。",
            "2、点其中一个值，表格只保留这一类数据；可多组一起选。",
            "3、再点一次同一项，可取消选中。",
            "4、某一组标题旁的「✕」只清这一组，不影响别的组。",
            "5、导出时，只导出当前筛完以后能看见的行。",
        ],
        f("ui_slicer.png"),
        0.34,
        page_num=9,
    )

    add_slide_text_block(
        prs,
        "操作步骤：表头排序和筛选",
        "排序点列名；筛选点漏斗。",
        [
            "1、排序：用鼠标点列标题（不要点漏斗）。第 1 次升序，第 2 次降序，第 3 次取消排序。",
            "2、看列名旁的 ▲▼，可判断当前排序方向。",
            "3、筛选：点列名旁的漏斗图标，在弹出框里搜索、勾选要保留的值。",
            "4、点「全选」「清空」可快速选或清空本列筛选。",
            "5、排序和筛选可以同时生效。",
        ],
        f("ui_header.png"),
        0.36,
        page_num=10,
    )

    add_slide_text_block(
        prs,
        "操作步骤：项目操作里各按钮",
        "先点顶部「导入数据」，再点下面的大按钮。",
        [
            "1、导入项目：把 Excel 贴进大表，需要时用「合并」「去空」（各一般只能用一次，以按钮是否变灰为准）。",
            "2、变更项目：改表格里的项目信息，可只显示已修改行，最后点确认。",
            "3、变更数据：只能改周列，改完会自动重算。",
            "4、删除项目：勾选要删的项目，核对后点确认（请谨慎）。",
            "5、指定 Beta~Ramp：勾选后保存。",
            "6、良率管理：进去做增加或清空；做完建议回主界面再点「查询」。",
        ],
        f("ui_project_ops.png"),
        0.35,
        page_num=11,
    )

    add_slide_text_block(
        prs,
        "操作步骤：单元格颜色怎么看",
        "看周列底色时，对照页面上的图例。",
        [
            "1、浅黄色：一般是手填或需要你确认的数。",
            "2、浅蓝色：一般是系统按公式算出来的数。",
            "3、浅绿或空白：常和 Plan Input 行是否为空有关，以图例为准。",
            "4、若颜色不对，先想是否手填过、是否点过「查询」刷新。",
        ],
        f("ui_change_legend.png"),
        0.38,
        page_num=12,
    )

    # ----- 分步操作（第 13～17 页）-----
    add_slide_text_only(
        prs,
        "操作步骤：变更数据弹窗",
        [
            "1、点「导入数据」→「变更数据」，打开弹窗。",
            "2、需要时先点「填充默认数据」，把当前年份已有数据带出来。",
            "3、项目那一类列（名称、厂区等）不要改，只能改周那一列日期下的数。",
            "4、可以从 Excel 复制粘贴，但只会贴到周列。",
            "5、改完一个格，点别处或按回车，系统会自动重算。",
            "6、要看谁改过，打开「变更数据修改记录」；时间显示到秒。",
        ],
        11.5,
        page_num=13,
    )

    add_slide_text_only(
        prs,
        "操作步骤：导入 / 变更项目",
        [
            "1、点「导入数据」→「导入项目」或「变更项目」。",
            "2、把 Excel 里的内容复制进大表，对齐列再检查几行样本。",
            "3、导入时如可用「合并」「去空」，各一般只能成功一次（按钮灰了就是用过了）。",
            "4、点表头漏斗可以筛行，方便查错。",
            "5、变更时打开「只显示已修改行」，核对后点「确认变更」。",
            "6、提交前再看一眼年份是否选对。",
        ],
        11.5,
        page_num=14,
    )

    add_slide_text_only(
        prs,
        "操作步骤：良率与明细刷新",
        [
            "1、在「良率」页或「良率管理」里改良率。",
            "2、改完后回到主界面。",
            "3、再点一次「查询」，让投产明细里的数跟新良率对齐。",
            "4、若发现明细没更新，多半是忘了点「查询」。",
        ],
        11.5,
        page_num=15,
    )

    add_slide_text_only(
        prs,
        "操作步骤：分页和导出范围",
        [
            "1、表格底下的分页只影响屏幕上一次看多少行，不影响库里总共有多少条。",
            "2、翻页不会改变「筛选结果」，只是换一页看。",
            "3、点「导出数据」时，导出的是当前筛选条件下能看到的全部行（与当前在第几页无关）。",
            "4、若导出是空的，检查切片器是不是筛太窄、表头是不是勾没了、Tab 对不对。",
        ],
        11.5,
        page_num=16,
    )

    add_slide_text_only(
        prs,
        "操作步骤：常见问题",
        [
            "1、导出没有表头字？先确认有没有上传模板，再让管理员对一下模板里的 sheet 名。",
            "2、和同事行数不一样？对一下年份、切片器、表头筛选，还有有没有人都点了「查询」。",
            "3、光学和模块对不上？对一下项目是否同一套、是否手填过格；手填的一般不会被公式改掉。",
        ],
        11.5,
        page_num=17,
    )

    # 填充第 2 页目录：圆角卡片超链接 + 顶层标题（链接须先于标题添加，标题最后绘制以置顶）
    fill_toc_slide_with_links(prs, toc_slide_index=1)

    try:
        prs.save(OUT)
        print("Wrote:", OUT)
    except PermissionError:
        alt = ROOT / "DemandPlan_manual_output.pptx"
        prs.save(alt)
        print("目标文件可能被占用，已改为写入:", alt)
    print("Assets:", len(assets), "files in", ASSETS_DIR)


if __name__ == "__main__":
    main()
