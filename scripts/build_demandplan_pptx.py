# -*- coding: utf-8 -*-
"""
生成《需求计划》用户说明 PPTX：每个逻辑点/模块单独一页，并预留截图区。
运行：python d:\\report\\scripts\\build_demandplan_pptx.py
"""
import os
from pptx import Presentation
from pptx.util import Inches, Pt
from pptx.enum.text import PP_ALIGN, MSO_ANCHOR
from pptx.enum.shapes import MSO_SHAPE
from pptx.dml.color import RGBColor

OUT_PATH = r"d:\report\budget\docs\DemandPlan-user-manual.pptx"
# 若目标文件被 PowerPoint 占用，将自动改存为该文件名
OUT_PATH_FALLBACK = r"d:\report\budget\docs\DemandPlan-user-manual-modules.pptx"
FONT = "Microsoft YaHei"
TITLE_COLOR = RGBColor(0x1E, 0x3A, 0x5F)
PLACEHOLDER_BG = RGBColor(0xEE, 0xF2, 0xF8)
PLACEHOLDER_BORDER = RGBColor(0x9A, 0xB0, 0xC8)
SUBTITLE_COLOR = RGBColor(0x47, 0x55, 0x69)

SECTION_COLORS = {
    "全局与工具栏": RGBColor(0x0E, 0x74, 0xAF),
    "切片器与Tab": RGBColor(0x0F, 0x76, 0x62),
    "弹窗": RGBColor(0x93, 0x32, 0xEA),
    "核心逻辑": RGBColor(0xB4, 0x53, 0x09),
    "附录": RGBColor(0x6B, 0x72, 0x80),
}


def _set_run_font(paragraph, size_pt=14, bold=False):
    for run in paragraph.runs:
        run.font.name = FONT
        run.font.size = Pt(size_pt)
        run.font.bold = bold


def add_title_bar(slide, title):
    box = slide.shapes.add_textbox(Inches(0.45), Inches(0.22), Inches(9.1), Inches(0.78))
    tf = box.text_frame
    tf.word_wrap = True
    p = tf.paragraphs[0]
    p.text = title
    p.font.name = FONT
    p.font.size = Pt(22)
    p.font.bold = True
    p.font.color.rgb = TITLE_COLOR
    return box


def add_bullet_block(slide, lines, top, height):
    box = slide.shapes.add_textbox(Inches(0.45), top, Inches(9.1), height)
    tf = box.text_frame
    tf.word_wrap = True
    for i, line in enumerate(lines):
        p = tf.paragraphs[0] if i == 0 else tf.add_paragraph()
        raw = line.strip()
        if raw.startswith("•") or raw.startswith("-"):
            p.text = raw
            p.level = 1
        else:
            p.text = line
            p.level = 0
        p.font.name = FONT
        p.font.size = Pt(12.5)
        p.space_after = Pt(4)
        p.font.color.rgb = RGBColor(0x1F, 0x29, 0x37)
    return box


def detect_section(title):
    if title.startswith("模块："):
        return "全局与工具栏"
    if title.startswith("Tab：") or "切片器" in title:
        return "切片器与Tab"
    if title.startswith("弹窗："):
        return "弹窗"
    if title.startswith("逻辑："):
        return "核心逻辑"
    return "附录"


def add_section_badge(slide, section_name):
    color = SECTION_COLORS.get(section_name, SECTION_COLORS["附录"])
    shape = slide.shapes.add_shape(MSO_SHAPE.ROUNDED_RECTANGLE, Inches(8.08), Inches(0.23), Inches(1.47), Inches(0.36))
    shape.fill.solid()
    shape.fill.fore_color.rgb = color
    shape.line.fill.background()
    tf = shape.text_frame
    tf.clear()
    p = tf.paragraphs[0]
    p.text = section_name
    p.alignment = PP_ALIGN.CENTER
    p.font.name = FONT
    p.font.size = Pt(10)
    p.font.bold = True
    p.font.color.rgb = RGBColor(0xFF, 0xFF, 0xFF)


def add_footer(slide, page_num, total_pages):
    box = slide.shapes.add_textbox(Inches(0.45), Inches(7.14), Inches(9.1), Inches(0.24))
    tf = box.text_frame
    tf.clear()
    p = tf.paragraphs[0]
    p.text = f"DemandPlan 用户说明  |  第 {page_num} / {total_pages} 页"
    p.alignment = PP_ALIGN.RIGHT
    p.font.name = FONT
    p.font.size = Pt(9)
    p.font.color.rgb = SUBTITLE_COLOR


def add_screenshot_placeholder(slide, top, height=Inches(3.72)):
    """底部大图区域：用户可删字后插入截图，或直接叠放图片。"""
    left = Inches(0.45)
    width = Inches(9.1)
    shape = slide.shapes.add_shape(MSO_SHAPE.RECTANGLE, left, top, width, height)
    shape.fill.solid()
    shape.fill.fore_color.rgb = PLACEHOLDER_BG
    line = shape.line
    line.color.rgb = PLACEHOLDER_BORDER
    line.width = Pt(1.5)
    try:
        from pptx.enum.dml import MSO_LINE_DASH_STYLE
        line.dash_style = MSO_LINE_DASH_STYLE.DASH
    except Exception:
        pass

    tf = shape.text_frame
    tf.clear()
    tf.vertical_anchor = MSO_ANCHOR.MIDDLE
    p = tf.paragraphs[0]
    p.text = "【截图占位】"
    p.alignment = PP_ALIGN.CENTER
    p.font.name = FONT
    p.font.size = Pt(18)
    p.font.bold = True
    p.font.color.rgb = PLACEHOLDER_BORDER

    p2 = tf.add_paragraph()
    p2.text = "（插入图片后覆盖本区域，建议保留核心操作按钮与筛选区域）"
    p2.alignment = PP_ALIGN.CENTER
    p2.font.name = FONT
    p2.font.size = Pt(11)
    p2.font.color.rgb = RGBColor(0x66, 0x75, 0x89)
    p2.space_before = Pt(10)

    p3 = tf.add_paragraph()
    p3.text = "建议：截图尺寸尽量横向铺满，保证文字清晰可读。"
    p3.alignment = PP_ALIGN.CENTER
    p3.font.name = FONT
    p3.font.size = Pt(10)
    p3.font.color.rgb = RGBColor(0x94, 0xA3, 0xB8)
    p3.space_before = Pt(6)

    return shape


def add_module_slide(prs, title, bullets, text_height=Inches(2.42)):
    """一页 = 标题 + 说明要点 + 截图占位。"""
    slide = prs.slides.add_slide(prs.slide_layouts[6])  # blank
    add_title_bar(slide, title)
    add_section_badge(slide, detect_section(title))
    bullet_top = Inches(1.02)
    add_bullet_block(slide, bullets, bullet_top, text_height)
    photo_top = bullet_top + text_height + Inches(0.1)
    add_screenshot_placeholder(slide, photo_top)
    return slide


def add_cover(prs):
    s = prs.slides.add_slide(prs.slide_layouts[6])
    box = s.shapes.add_textbox(Inches(0.7), Inches(1.9), Inches(8.6), Inches(2.4))
    tf = box.text_frame
    p = tf.paragraphs[0]
    p.text = "需求计划（Demand Plan）"
    p.font.name = FONT
    p.font.size = Pt(34)
    p.font.bold = True
    p.font.color.rgb = TITLE_COLOR
    p = tf.add_paragraph()
    p.text = "分模块说明 + 截图预留版"
    p.font.size = Pt(20)
    p.space_before = Pt(10)
    p = tf.add_paragraph()
    p.text = "路由 /demandPlan  ·  Vue：DemandPlan.vue"
    p.font.size = Pt(12)
    p.font.color.rgb = RGBColor(0x64, 0x74, 0x8B)
    p.space_before = Pt(18)
    p = tf.add_paragraph()
    p.text = "除本页外，各章节页下方均含「截图占位」虚线框，可自行替换为界面截图。"
    p.font.size = Pt(11)
    p.font.color.rgb = RGBColor(0x47, 0x55, 0x69)
    p.space_before = Pt(28)


def add_legend_slide(prs):
    """单独一页：如何放截图。"""
    slide = prs.slides.add_slide(prs.slide_layouts[6])
    add_title_bar(slide, "如何替换截图占位")
    add_section_badge(slide, "附录")
    lines = [
        "每页结构：上方标题 → 中间文字说明 → 下方灰色虚线框为预留区。",
        "方式一：选中虚线框按 Delete 删除，再「插入 → 图片」放入截图并拖满下方区域。",
        "方式二：将截图直接粘贴到幻灯片，右键「置于底层」或删除占位框文字层。",
        "建议分辨率：宽度与幻灯片相近即可；关键按钮、切片器、弹窗标题尽量入镜。",
        "若一页放不下：可复制本页，拆成「说明 + 全屏截图」两页使用。",
    ]
    add_bullet_block(slide, lines, Inches(1.02), Inches(2.0))
    add_screenshot_placeholder(slide, Inches(3.25), height=Inches(3.95))
    # 本页占位可放「示例：空白桌面或浏览器框」示意，用户可整页替换
    return slide

def add_toc_slide(prs):
    """目录页。"""
    slide = prs.slides.add_slide(prs.slide_layouts[6])
    add_title_bar(slide, "目录")
    add_section_badge(slide, "附录")
    lines = [
        "一、全局与工具栏",
        "• 路由与首次加载、月份范围、查询、清除筛选、冻结列、备注、导入导出入口、加载遮罩",
        "二、切片器与各 Tab 页面",
        "• 投产明细 / Beta~Ramp / 投产汇总-周 / 项目投产汇总-月度 / 总结 / 良率",
        "三、项目操作与弹窗",
        "• 导入项目、变更项目、变更数据、删除项目、指定 Beta~Ramp、良率管理、模板上传、备注编辑、导出模式",
        "四、核心逻辑说明",
        "• 唯一索引、period_cell_source、Plan Output 计算、光学回填模块、reconcile、导出过滤序列化",
        "五、附录",
        "• 填写规则与公式规则（建议配 Tooltip 截图）",
    ]
    add_bullet_block(slide, lines, Inches(1.02), Inches(5.7))
    return slide


def main():
    prs = Presentation()
    prs.slide_width = Inches(10)
    prs.slide_height = Inches(7.5)

    add_cover(prs)
    add_toc_slide(prs)
    add_legend_slide(prs)

    # ---- 全局与工具栏（逐项）----
    modules = [
        (
            "模块：路由与首次加载",
            [
                "路径：/demandPlan（以实际部署为准）。",
                "进入页面后：写入默认月份范围、重建周/月列；并行请求主表、Beta 列表、良率、模板列表。",
                "随后执行 reconcile：灌入周列来源、推断手填、再跑 Plan Output 公式链。",
            ],
        ),
        (
            "模块：月份范围选择",
            [
                "控件：月份区间选择器（起止月）。",
                "变更时：重建日期驱动列；清空所有 Tab 表头筛选；分页回到第 1 页。",
                "若当前停留在「良率」Tab，会按新区间重新加载良率数据。",
            ],
        ),
        (
            "模块：查询按钮",
            [
                "必须先选择有效月份范围，否则提示「请先选择月份范围」。",
                "点击后：清空表头筛选；明细/Beta/良率分页归 1；并行加载主数据、Beta、良率、模板。",
                "完成后对 Plan Output 做来源与公式协调，并提示「查询完成」。",
            ],
        ),
        (
            "模块：清除筛选",
            [
                "一键清空：各 Tab 切片器、各 Tab 表头筛选、所有 Tab 排序、工具栏多列关键字条件。",
                "不修改已选的月份范围。",
                "明细 / Beta / 良率分页回到第 1 页。",
            ],
        ),
        (
            "模块：冻结列（仅投产明细 Tab）",
            [
                "仅在「投产明细」Tab 显示该按钮。",
                "开启后：汇总列左侧的维度列在横向滚动时保持固定，便于对照周列。",
                "再次点击可关闭冻结。",
            ],
        ),
        (
            "模块：单元格备注（工具栏入口）",
            [
                "仅在「投产明细」显示；也可双击某一单元格打开同一备注对话框。",
                "用于对某一格补充文字说明；有备注的格显示小角标，悬停可看摘要。",
                "备注与行维度 + 列名关联，提交到后端接口。",
            ],
        ),
        (
            "模块：导入数据按钮",
            [
                "打开「项目操作」对话框：左侧为项目需求相关操作，右侧为良率入口。",
                "内含：导入项目、变更项目、变更数据、删除项目、指定 Beta~Ramp、良率管理。",
            ],
        ),
        (
            "模块：导出数据按钮",
            [
                "先弹出「导出模式」对话框：选择导出范围、月份区间等。",
                "请求中携带各 Tab 切片器、表头筛选、排序等，与当前界面口径一致。",
                "若选「按投产明细筛选导出」，会把前端已过滤/重算后的行传给后端。",
            ],
        ),
        (
            "模块：全页加载遮罩",
            [
                "在 Tab 切换、查询、改月份、切片器/表头筛选、部分分页切换等耗时操作时显示。",
                "避免用户重复点击；完成后自动消失。",
            ],
        ),
        # ---- 切片器（按 Tab）----
        (
            "模块：切片器 — 投产明细 / 总结",
            [
                "字段：PC、产品组、PM、厂区、线别、制程、Item。",
                "同一字段可多选；该字段未选任何项表示「此维度不过滤」。",
                "点击标题旁 ✕ 可只清除该字段。总结 Tab 与投产明细共用同一套切片器数据逻辑。",
            ],
        ),
        (
            "模块：切片器 — Beta~Ramp 项目",
            [
                "字段：PC、产品组、PM、厂区、线别、制程、Item。",
                "仅作用于已标记为 Beta~Ramp 的项目子集。",
            ],
        ),
        (
            "模块：切片器 — 投产汇总（周）",
            [
                "字段：厂区、线别、制程、Item、PM。",
                "过滤后再按「厂区+线别+制程+Item」聚合周列求和。",
            ],
        ),
        (
            "模块：切片器 — 项目投产汇总（月度）",
            [
                "字段：厂区、线别、Item、PM、产品组。",
                "过滤后按「厂区+线别+项目名称+制程」分组，周数据 rollup 到自然月。",
            ],
        ),
        (
            "模块：切片器 — 良率",
            [
                "字段：PC、产品组、PM、厂区、线别。",
                "与良率表数据联动；切换后良率分页会回到第 1 页。",
            ],
        ),
        # ---- 各 Tab 表格 ----
        (
            "Tab：投产明细（表格行为）",
            [
                "每项目固定 3 行：Plan Input / Real Input / Plan Output；左侧维度列三行合并。",
                "已指定为 Beta~Ramp 的项目不出现在本 Tab。",
                "主表为只读展示；改数请通过「项目操作 → 变更数据」。",
                "支持框选、Shift 扩展选区；Ctrl/Cmd+C 复制为制表符文本。",
            ],
        ),
        (
            "Tab：投产明细（表头筛选与排序）",
            [
                "列头点击：升序 → 降序 → 取消排序。",
                "漏斗图标：勾选要保留的列值（支持搜索、全选/反选逻辑）。",
                "列宽可拖拽调整（部分列）。",
            ],
        ),
        (
            "Tab：投产明细（分页与统计）",
            [
                "底部分页：可改每页条数；切换页码会重置选中格到安全位置。",
                "统计：总条数 + 去重后的「项目」个数（8 维键 + 3 行 Item 为 1 项目）。",
            ],
        ),
        (
            "Tab：Beta~Ramp 项目",
            [
                "数据结构与投产明细一致，仅展示 Beta~Ramp 集合内项目。",
                "同样有表头筛选、排序、分页与周列配色规则（与明细一致）。",
            ],
        ),
        (
            "Tab：投产汇总 — 周",
            [
                "按厂区、线别、制程、Item 分组，对各周列求和。",
                "厂区 / 线别 / 制程列：连续相同值纵向合并。",
                "周列数值大于 0 时浅黄底（与明细「来源色」规则不同）。",
            ],
        ),
        (
            "Tab：项目投产汇总 — 月度",
            [
                "分组键：厂区、线别、项目名称、制程（不含 Item）。",
                "表底合计行：对月度列求和。",
            ],
        ),
        (
            "Tab：总结",
            [
                "按产品组是否为「相干」拆成「非相干」「相干」两段。",
                "每组合生成三行：Plan Input、Real Input、input 达成（达成周列 = Real/Plan 百分比）。",
                "「input 达成」行汇总列显示为「-」。",
            ],
        ),
        (
            "Tab：良率",
            [
                "独立接口按年份加载；列含固定维度 + 按区间生成的日期列。",
                "可表头筛选、排序、分页；与投产公式中的良率匹配键一致。",
            ],
        ),
        # ---- 弹窗 ----
        (
            "弹窗：项目操作（总入口）",
            [
                "从顶部「导入数据」打开。",
                "网格按钮：导入项目、变更项目、变更数据、删除项目、指定 Beta~Ramp；右侧为良率管理。",
            ],
        ),
        (
            "弹窗：导入项目",
            [
                "支持粘贴；可先「合并」将每 3 行并为 1 项目行、「去空」清理空行（合并仅可操作一次）。",
                "确认后展开为 Plan/Real/Output 三行写入；提交前校验唯一索引。",
            ],
        ),
        (
            "弹窗：变更项目",
            [
                "载入当前年份项目行；可切换「仅显示已修改」。",
                "提交时只提交有变化的行；带变更前旧值用于后端唯一性校验。",
            ],
        ),
        (
            "弹窗：变更数据（主编辑）",
            [
                "Excel 式编辑周列与维度；支持撤销/重做、插入删除行、框选统计。",
                "确认前执行公式级联；与打开时快照比对，仅提交变更行。",
                "周列附带 period_cell_source（manual / formula）写入后端。",
            ],
        ),
        (
            "弹窗：删除项目",
            [
                "从当前项目清单多选；确认后永久删除该项目全部数据。",
                "操作不可恢复，请谨慎。",
            ],
        ),
        (
            "弹窗：指定 Beta~Ramp 项目",
            [
                "表格多选：勾选 = 标记为 Beta~Ramp；未勾选保留在投产明细。",
                "保存后刷新列表与切片器选项。",
            ],
        ),
        (
            "弹窗：良率管理",
            [
                "入口：项目操作 → 良率管理。",
                "支持删除全部、修改、新增良率（具体以后端与表单为准）。",
                "保存良率后会触发投产明细中与良率相关的重算。",
            ],
        ),
        (
            "弹窗：上传导出模板",
            [
                "上传 xlsx 作为导出样式模板；多次上传同分类取最新一条。",
                "约定：第 10 行为表头、第 11 行起写数据；Sheet 名须与系统列表一致。",
            ],
        ),
        (
            "弹窗：单元格备注编辑",
            [
                "展示列名、项目名与代码；可新增备注、查看历史、删除单条备注。",
                "与明细表角标、悬停提示联动。",
            ],
        ),
        (
            "弹窗：导出模式选择",
            [
                "典型选项：全量导出、按当前筛选口径导出、与变更日志节点相关导出等。",
                "需选择导出所用月份区间（可与顶部查询区间一致）。",
            ],
        ),
        # ---- 纯逻辑（无单一 UI 时可截「公式说明」tooltip 或代码注释屏）----
        (
            "逻辑：demand_plan_data 唯一索引",
            [
                "键：year + PC、产品组、PM、项目名称、项目代码、厂区、线别、制程、Item。",
                "导入 / 变更数据 / 变更项目 等提交前前端会做重复检测，避免违反唯一约束。",
            ],
        ),
        (
            "逻辑：周列来源 period_cell_source",
            [
                "取值：manual（手填）或 formula（公式生成）。",
                "手填有值时公式不会覆盖；清空单元格会清除来源标记。",
                "与 DB 字段对齐，用于导出带底色与审计。",
            ],
        ),
        (
            "逻辑：Plan Output 计算公式",
            [
                "已投产：当周 Real Input 有值 → Plan Output = Real × 匹配良率（按项目五键匹配）。",
                "未投产：用 Plan Input × 良率；良率非法或空则跳过乘法。",
                "制程周期：决定从哪一周取 Input 填到当前 Output 周。",
            ],
        ),
        (
            "逻辑：光学 Plan Output → 模块 Plan Input",
            [
                "仅对特定制程类型参与：光学产出汇总后按厂区/线别映射写回模块 Plan Input。",
                "若某格已为手填且有值，同步时保留手填标记。",
            ],
        ),
        (
            "逻辑：加载后 reconcile（协调）",
            [
                "顺序：清空内存来源 Map → 从行 JSON 灌入后端来源 → 推断与公式不一致为手填 → 全量跑公式。",
                "保证界面配色与导出底色与当前数据一致。",
            ],
        ),
        (
            "逻辑：导出 filters 序列化",
            [
                "导出请求体包含：各切片器选中值、各 Tab 表头筛选、排序规则、工具栏多列关键字等。",
                "后端按与前端相同规则过滤/排序，保证导出与所见一致。",
            ],
        ),
        (
            "附录：填写规则与公式规则（界面 Tooltip）",
            [
                "投产明细 / 变更数据 底部可查看「填写规则」「公式规则」与色块图例。",
                "截图建议：鼠标悬停在「填写规则」上展开 Tooltip 后截屏，贴到本页占位区。",
            ],
        ),
    ]

    for title, bullets in modules:
        add_module_slide(prs, title, bullets)

    # 所有页面统一页脚页码（封面除外）
    total_pages = len(prs.slides)
    for idx, slide in enumerate(prs.slides, start=1):
        if idx == 1:
            continue
        add_footer(slide, idx, total_pages)

    out_dir = os.path.dirname(OUT_PATH)
    os.makedirs(out_dir, exist_ok=True)
    try:
        prs.save(OUT_PATH)
        saved = OUT_PATH
    except PermissionError:
        prs.save(OUT_PATH_FALLBACK)
        saved = OUT_PATH_FALLBACK
        print("注意：主文件被占用，已改存为:", OUT_PATH_FALLBACK)
    print("Saved:", saved)
    print("Slides:", len(prs.slides))


if __name__ == "__main__":
    main()
