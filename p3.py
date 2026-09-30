# -*- coding: utf-8 -*-
from p2 import *

# ============ 4. 瓶颈明细 做了什么 ============
s=prs.slides.add_slide(BLANK)
bg(s)
num_label(s,Inches(0.9),Inches(0.6),'02')
text(s,Inches(2.0),Inches(0.75),Inches(10),Inches(0.5),'瓶颈明细：做了什么',size=26,color=INK,bold=True)
text(s,Inches(2.0),Inches(1.3),Inches(10),Inches(0.35),'一条线打通：前端 → 后端 → 数据库',size=11,color=MUTED)
line(s,Inches(0.95),Inches(1.85),Inches(12.4),Inches(1.85),LGRAY,1.0)

cols=[('前端页面',GREEN,LGREEN,'budget/.../pvaBottleneckDetail',[
 '上传 Excel 一键替换我的数据',
 '「生成瓶颈并导出」一键出表',
 '投产计划库内预览 + 刷新',
 '拆月任务轮询 + 错误兜底']),
('后端服务',ORANGE,LORANGE,'pva-service/.../bottleneck',[
 '解析 8 类源 Sheet 入库',
 '一键导出多 Sheet + 公式',
 '拆月成周（存储过程 + 异步）',
 '风险料号评估 + 备注回写']),
('数据库',INK,LGRAY,'SQL Server · 9 张业务表',[
 '投产计划 / BOM / 物料主数据',
 'RD 需求 / 库存 / 库存禁用',
 '到料计划 / 库位归属 / 备注',
 '按用户隔离 + 批次管理'])]
x=Inches(0.95); cw=Inches(3.83); ch=Inches(4.7); cy=Inches(2.15)
for title,fg,lf,sub,items in cols:
    rrect(s,x,cy,cw,ch,WHITE,line=LGRAY,lw=1.0)
    rect(s,x,cy,cw,Inches(0.7),lf)
    text(s,x+Inches(0.25),cy+Inches(0.1),cw,Inches(0.4),title,size=16,color=fg,bold=True)
    text(s,x+Inches(0.25),cy+Inches(0.42),cw,Inches(0.25),sub,size=10,color=MUTED)
    bullets(s,x+Inches(0.25),cy+Inches(0.9),cw-Inches(0.4),ch-Inches(1.0),items,size=12,color=INK,gap=8)
    x+=cw+Inches(0.25)

text(s,Inches(0.95),Inches(7.05),Inches(11.5),Inches(0.35),
 '数据流：Excel 上传 → 解析入库 → 一键导出回写公式 / 备注 / 折叠 → 多 Sheet 输出',
 size=11,color=MUTED,align=PP_ALIGN.CENTER)

# ============ 5. 怎么做 1：导入 + 导出 ============
s=prs.slides.add_slide(BLANK)
bg(s)
num_label(s,Inches(0.9),Inches(0.6),'03')
text(s,Inches(2.0),Inches(0.75),Inches(10),Inches(0.5),'瓶颈明细：怎么做的',size=26,color=INK,bold=True)
text(s,Inches(2.0),Inches(1.3),Inches(10),Inches(0.35),'导入解析 · 一键导出',size=11,color=MUTED)
line(s,Inches(0.95),Inches(1.85),Inches(12.4),Inches(1.85),LGRAY,1.0)

# 导入
rrect(s,Inches(0.95),Inches(2.15),Inches(5.7),Inches(4.9),WHITE,line=LGRAY,lw=1.0)
text(s,Inches(1.2),Inches(2.3),Inches(5),Inches(0.4),'导入解析',size=16,color=GREEN,bold=True)
text(s,Inches(1.2),Inches(2.7),Inches(5.2),Inches(0.3),'8 类源 Sheet 一次入库，按用户隔离 + 批量替换',size=11,color=GRAY)
bullets(s,Inches(1.2),Inches(3.2),Inches(5.2),Inches(3.8),[
 '按 Sheet 名分发解析，兼容表头漂移与合并单元格。',
 '批量插入 + 先清旧再写新，大文件 1~3 分钟入库。',
 '所有查询按 UploadUser 过滤，admin 可看全部。',
 '时间列统一存文本、报废率列放宽，避免格式不一致丢数据。'],size=12,color=INK,gap=8)

# 导出
rrect(s,Inches(6.85),Inches(2.15),Inches(5.55),Inches(4.9),WHITE,line=LGRAY,lw=1.0)
text(s,Inches(7.1),Inches(2.3),Inches(5),Inches(0.4),'一键导出',size=16,color=ORANGE,bold=True)
text(s,Inches(7.1),Inches(2.7),Inches(5.2),Inches(0.3),'需求汇总 + 瓶颈汇总 + 各机种 Sheet，名与模板一致',size=11,color=GRAY)
bullets(s,Inches(7.1),Inches(3.2),Inches(5.2),Inches(3.8),[
 '按投产计划自动生成各机种页签，Sheet 名一一对应。',
 '公式直接注入 sheet XML，数千条公式不靠 POI 逐格写。',
 'SXSSF 流式写 + 流式打包，大库导出不 OOM。',
 '各阶段耗时埋点返回前端，便于定位性能瓶颈。'],size=12,color=INK,gap=8)

# ============ 6. 怎么做 2：拆月 + 风险 ============
s=prs.slides.add_slide(BLANK)
bg(s)
num_label(s,Inches(0.9),Inches(0.6),'03')
text(s,Inches(2.0),Inches(0.75),Inches(10),Inches(0.5),'瓶颈明细：怎么做的',size=26,color=INK,bold=True)
text(s,Inches(2.0),Inches(1.3),Inches(10),Inches(0.35),'拆月成周 · 风险料号评估',size=11,color=MUTED)
line(s,Inches(0.95),Inches(1.85),Inches(12.4),Inches(1.85),LGRAY,1.0)

# 拆月
rrect(s,Inches(0.95),Inches(2.15),Inches(5.7),Inches(4.9),WHITE,line=LGRAY,lw=1.0)
text(s,Inches(1.2),Inches(2.3),Inches(5),Inches(0.4),'拆月成周',size=16,color=GREEN,bold=True)
text(s,Inches(1.2),Inches(2.7),Inches(5.2),Inches(0.3),'月列自动拆成 4 周，配合拆基准表一键执行',size=11,color=GRAY)
bullets(s,Inches(1.2),Inches(3.2),Inches(5.2),Inches(3.8),[
 '存储过程把月列拆到第 4 周，前 3 周空列插入。',
 '按月号自动生成「7/1`7/7」形式周标签。',
 '大库拆月走异步任务，前端 3 秒轮询状态。',
 '投产/需求汇总无月列时自动跳过，只拆 RD/到料。'],size=12,color=INK,gap=8)

# 风险
rrect(s,Inches(6.85),Inches(2.15),Inches(5.55),Inches(4.9),WHITE,line=LGRAY,lw=1.0)
text(s,Inches(7.1),Inches(2.3),Inches(5),Inches(0.4),'风险料号评估',size=16,color=ORANGE,bold=True)
text(s,Inches(7.1),Inches(2.7),Inches(5.2),Inches(0.3),'按缺口/到料/库存算风险，结果落到导出 Excel',size=11,color=GRAY)
bullets(s,Inches(7.1),Inches(3.2),Inches(5.2),Inches(3.8),[
 '按各周期缺口、到料、库存计算风险等级。',
 '标记各周期是否风险，驱动颜色高亮。',
 '瓶颈汇总 Sheet 风险料号红色标识。',
 '风险结果直接落到导出公式，前端不重算。'],size=12,color=INK,gap=8)
