# -*- coding: utf-8 -*-
from t2 import *

# ============ 5. 扉页 02 ============
section_divider('02','瓶颈明细：做了什么','What I built — 前端 · 后端 · 数据库')

# ============ 6. 整体方案 三列 ============
s=prs.slides.add_slide(BLANK)
base(s)
content_header(s,'02','瓶颈明细：做了什么','前端 → 后端 → 数据库，一条线打通')
cols=[('前端页面',GREEN:=PRIMARY,SOFT,'budget / pvaBottleneckDetail',[
 '上传 Excel 一键替换我的数据','「生成瓶颈并导出」一键出表',
 '投产计划库内预览 + 刷新','拆月任务轮询 + 错误兜底']),
('后端服务',ACCENT,RGBColor(0xFB,0xE9,0xE3),'pva-service / bottleneck',[
 '解析 8 类源 Sheet 入库','一键导出多 Sheet + 公式注入',
 '拆月成周（存储过程 + 异步）','风险料号评估 + 备注回写']),
('数据库',INK,LGRAY,'SQL Server · 9 张业务表',[
 '投产计划 / BOM / 物料主数据','RD 需求 / 库存 / 库存禁用',
 '到料计划 / 库位归属 / 备注','按用户隔离 + 批次管理'])]
x=Inches(0.6); cw=Inches(3.95); ch=Inches(4.85); cy=Inches(1.85)
for i,(title,fg,lf,sub,items) in enumerate(cols):
    card(s,x,cy,cw,ch,accent=fg)
    # 顶部色条头
    rrect(s,x,cy,cw,Inches(0.72),lf,line=None,r=0.04)
    text(s,x+Inches(0.25),cy+Inches(0.08),cw,Inches(0.4),title,size=16,color=fg,bold=True)
    text(s,x+Inches(0.25),cy+Inches(0.42),cw,Inches(0.25),sub,size=10,color=MUTED2)
    # 编号点列表
    yy=cy+Inches(0.95)
    for it in items:
        oval(s,x+Inches(0.28),yy+Inches(0.06),Inches(0.16),Inches(0.16),fg)
        text(s,x+Inches(0.6),yy-Inches(0.02),cw-Inches(0.8),Inches(0.7),it,size=12,color=INK)
        yy+=Inches(0.92)
    x+=cw+Inches(0.27)
# 底部数据流
rrect(s,Inches(0.6),Inches(6.85),Inches(12.13),Inches(0.32),SOFT,line=None)
text(s,Inches(0.6),Inches(6.88),Inches(12.13),Inches(0.3),
 '数据流：Excel 上传 → 解析入库 → 一键导出回写公式 / 备注 / 折叠 → 多 Sheet 输出',
 size=11,color=MUTED,align=PP_ALIGN.CENTER)
footer(s)

# ============ 7. 怎么做 导入+导出 ============
s=prs.slides.add_slide(BLANK)
base(s)
content_header(s,'03','瓶颈明细：怎么做的','导入解析 · 一键导出')
# 导入
card(s,Inches(0.6),Inches(1.85),Inches(6.05),Inches(4.95),accent=PRIMARY)
# 头部数字标
oval(s,Inches(0.9),Inches(2.1),Inches(0.5),Inches(0.5),PRIMARY)
text(s,Inches(0.9),Inches(2.1),Inches(0.5),Inches(0.5),'1',size=16,color=WHITE,bold=True,align=PP_ALIGN.CENTER,anchor=MSO_ANCHOR.MIDDLE)
text(s,Inches(1.55),Inches(2.1),Inches(5),Inches(0.5),'导入解析',size=17,color=PRIMARY,bold=True,anchor=MSO_ANCHOR.MIDDLE)
text(s,Inches(1.55),Inches(2.55),Inches(5),Inches(0.3),'8 类源 Sheet 一次入库，按用户隔离 + 批量替换',size=10,color=MUTED)
bullets(s,Inches(0.9),Inches(3.25),Inches(5.5),Inches(3.4),[
 '按 Sheet 名分发解析，兼容表头漂移与合并单元格。',
 '批量插入 + 先清旧再写新，大文件 1~3 分钟入库。',
 '所有查询按 UploadUser 过滤，admin 可看全部。',
 '时间列统一存文本、报废率列放宽，避免格式不一致丢数据。'],size=12,color=INK,gap=9,marker='—',mcolor=PRIMARY)
# 导出
card(s,Inches(6.85),Inches(1.85),Inches(5.88),Inches(4.95),accent=ACCENT)
oval(s,Inches(7.15),Inches(2.1),Inches(0.5),Inches(0.5),ACCENT)
text(s,Inches(7.15),Inches(2.1),Inches(0.5),Inches(0.5),'2',size=16,color=WHITE,bold=True,align=PP_ALIGN.CENTER,anchor=MSO_ANCHOR.MIDDLE)
text(s,Inches(7.8),Inches(2.1),Inches(5),Inches(0.5),'一键导出',size=17,color=ACCENT,bold=True,anchor=MSO_ANCHOR.MIDDLE)
text(s,Inches(7.8),Inches(2.55),Inches(5),Inches(0.3),'需求汇总 + 瓶颈汇总 + 各机种 Sheet',size=10,color=MUTED)
bullets(s,Inches(7.15),Inches(3.25),Inches(5.4),Inches(3.4),[
 '按投产计划自动生成各机种页签，Sheet 名一一对应。',
 '公式直接注入 sheet XML，数千条公式不靠 POI 逐格写。',
 'SXSSF 流式写 + 流式打包，大库导出不 OOM。',
 '各阶段耗时埋点返回前端，便于定位性能瓶颈。'],size=12,color=INK,gap=9,marker='—',mcolor=ACCENT)
footer(s)

# ============ 8. 怎么做 拆月+风险 ============
s=prs.slides.add_slide(BLANK)
base(s)
content_header(s,'03','瓶颈明细：怎么做的','拆月成周 · 风险料号评估')
# 拆月
card(s,Inches(0.6),Inches(1.85),Inches(6.05),Inches(4.95),accent=PRIMARY)
oval(s,Inches(0.9),Inches(2.1),Inches(0.5),Inches(0.5),PRIMARY)
text(s,Inches(0.9),Inches(2.1),Inches(0.5),Inches(0.5),'3',size=16,color=WHITE,bold=True,align=PP_ALIGN.CENTER,anchor=MSO_ANCHOR.MIDDLE)
text(s,Inches(1.55),Inches(2.1),Inches(5),Inches(0.5),'拆月成周',size=17,color=PRIMARY,bold=True,anchor=MSO_ANCHOR.MIDDLE)
text(s,Inches(1.55),Inches(2.55),Inches(5),Inches(0.3),'月列自动拆成 4 周，配合拆基准表一键执行',size=10,color=MUTED)
bullets(s,Inches(0.9),Inches(3.25),Inches(5.5),Inches(3.4),[
 '存储过程把月列拆到第 4 周，前 3 周空列插入。',
 '按月号自动生成「7/1`7/7」形式周标签。',
 '大库拆月走异步任务，前端 3 秒轮询状态。',
 '投产/需求汇总无月列时自动跳过，只拆 RD/到料。'],size=12,color=INK,gap=9,marker='—',mcolor=PRIMARY)
# 风险
card(s,Inches(6.85),Inches(1.85),Inches(5.88),Inches(4.95),accent=ACCENT)
oval(s,Inches(7.15),Inches(2.1),Inches(0.5),Inches(0.5),ACCENT)
text(s,Inches(7.15),Inches(2.1),Inches(0.5),Inches(0.5),'4',size=16,color=WHITE,bold=True,align=PP_ALIGN.CENTER,anchor=MSO_ANCHOR.MIDDLE)
text(s,Inches(7.8),Inches(2.1),Inches(5),Inches(0.5),'风险料号评估',size=17,color=ACCENT,bold=True,anchor=MSO_ANCHOR.MIDDLE)
text(s,Inches(7.8),Inches(2.55),Inches(5),Inches(0.3),'按缺口/到料/库存算风险，结果落到导出 Excel',size=10,color=MUTED)
bullets(s,Inches(7.15),Inches(3.25),Inches(5.4),Inches(3.4),[
 '按各周期缺口、到料、库存计算风险等级。',
 '标记各周期是否风险，驱动颜色高亮。',
 '瓶颈汇总 Sheet 风险料号红色标识。',
 '风险结果直接落到导出公式，前端不重算。'],size=12,color=INK,gap=9,marker='—',mcolor=ACCENT)
footer(s)
