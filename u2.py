# -*- coding: utf-8 -*-
from u1 import *

# ============ 1. 封面 ============
s=prs.slides.add_slide(BLANK)
base(s)
# 右上水印巨号
text(s,Inches(8.6),Inches(0.3),Inches(5),Inches(3),'26',size=320,color=WMTX,bold=True)
# 左上小标
hair(s,Inches(0.7),Inches(0.85),Inches(1.2),Inches(0.85),TEAL,2.0)
text(s,Inches(0.7),Inches(0.95),Inches(8),Inches(0.4),'NEW EMPLOYEE  ·  STAGE REPORT',size=11,color=TEAL,bold=True)
# 主标题
text(s,Inches(0.7),Inches(2.5),Inches(10),Inches(0.5),'项目价值分析 / 瓶颈明细',size=18,color=AMBER,bold=True)
text(s,Inches(0.7),Inches(3.05),Inches(11),Inches(1.4),'让 PMC 不再手工拼表',size=58,color=INK,bold=True)
text(s,Inches(0.7),Inches(4.5),Inches(11),Inches(0.6),'从 1~3 小时 Excel 手工活，到一键分钟级出表',size=20,color=SLATE)
# 底部细线 + 元信息
hair(s,Inches(0.7),Inches(6.0),Inches(12.63),Inches(6.0),HAIR,0.75)
text(s,Inches(0.7),Inches(6.15),Inches(3),Inches(0.3),'汇报人',size=10,color=MUTED)
text(s,Inches(0.7),Inches(6.45),Inches(3),Inches(0.35),'__________',size=14,color=INK,bold=True)
text(s,Inches(4.0),Inches(6.15),Inches(4),Inches(0.3),'部门',size=10,color=MUTED)
text(s,Inches(4.0),Inches(6.45),Inches(4),Inches(0.35),'PMC 供应链系统组',size=14,color=INK,bold=True)
text(s,Inches(8.0),Inches(6.15),Inches(4),Inches(0.3),'日期',size=10,color=MUTED)
text(s,Inches(8.0),Inches(6.45),Inches(4),Inches(0.35),'2026.09',size=14,color=INK,bold=True)

# ============ 2. 目录 ============
s=prs.slides.add_slide(BLANK)
base(s)
text(s,Inches(0.7),Inches(0.7),Inches(8),Inches(0.5),'目  录',size=30,color=INK,bold=True)
text(s,Inches(0.7),Inches(1.25),Inches(8),Inches(0.35),'CONTENTS',size=11,color=MUTED)
hair(s,Inches(0.7),Inches(1.75),Inches(12.63),Inches(1.75),HAIR,0.75)
items=[('01','业务背景：PMC 原来怎么干','每月手工拼瓶颈明细表，耗时且易错'),
('02','我做了什么：瓶颈明细系统','上传 Excel 一键出表，数据沉淀可追溯'),
('03','解决了什么问题','效率 · 质量 · 协作 · 沉淀 四个价值'),
('04','D:\\新 模板库：统一管理','13 个业务模板 + 3D 看板 + 库存集'),
('05','阶段成果与后续','量化成果与下一步计划')]
y=Inches(2.15)
for i,(no,t,d) in enumerate(items):
    text(s,Inches(0.7),y,Inches(1.0),Inches(0.5),no,size=15,color=TEAL,bold=True)
    text(s,Inches(1.7),y-Inches(0.02),Inches(8.5),Inches(0.4),t,size=17,color=INK,bold=True)
    text(s,Inches(1.7),y+Inches(0.36),Inches(9.5),Inches(0.35),d,size=12,color=MUTED)
    if i<len(items)-1: hair(s,Inches(0.7),y+Inches(0.85),Inches(12.63),y+Inches(0.85),HAIR,0.5)
    y+=Inches(0.95)

# ============ 3. 业务背景 ============
s=prs.slides.add_slide(BLANK)
base(s)
page_header(s,'01  业务背景','PMC 原来怎么干','每月手工拼「瓶颈明细」Excel，源数据 8 类、机种几十个、周期列几十列')
# 左：场景描述
text(s,Inches(0.7),Inches(2.3),Inches(7),Inches(0.4),'原来每月的场景',size=16,color=TEAL,bold=True)
list_items(s,Inches(0.7),Inches(2.85),Inches(7.0),Inches(4.0),[
 '从 SAP / MES / RD 多处导出 8 类源数据，手工拼到一张总表。',
 '几十个机种、几十列周期，复制粘贴易错，一错全月返工。',
 '替代组、到料计划、备注靠 Excel 来回传，跨人协作靠拷文件。',
 '每次重传重算，历史数据不留底，无法追溯和复盘。'],size=13,gap=12,marker='—',mcolor=TEAL)
# 右：痛点量化（3 个数字卡）
value_card(s,Inches(8.3),Inches(2.3),Inches(4.3),Inches(1.45),'1~3h','每月做一张表',  '纯手工拼 Excel，月度重复劳动',accent=AMBER)
value_card(s,Inches(8.3),Inches(3.95),Inches(4.3),Inches(1.45),'8 类','源数据分散',  'SAP / MES / RD 多处导出再合并',accent=TEAL)
value_card(s,Inches(8.3),Inches(5.6),Inches(4.3),Inches(1.45),'0','数据沉淀',  '重传重算，历史不留底、不可追溯',accent=AMBER)

# ============ 4. 我做了什么 ============
s=prs.slides.add_slide(BLANK)
base(s)
page_header(s,'02  我做了什么','瓶颈明细系统','一个网页 + 一套后端，让 PMC 上传 Excel 就能出表')
# 一句话方案
rrect(s,Inches(0.7),Inches(2.25),Inches(12.0),Inches(0.95),fill=SOFT,line=None,r=0.06)
text(s,Inches(1.0),Inches(2.4),Inches(11.5),Inches(0.7),
 'PMC 只需：上传 Excel  →  点「生成瓶颈并导出」  →  拿到带公式/备注/折叠的完整成品',
 size=15,color=INK,bold=True,anchor=MSO_ANCHOR.MIDDLE)
# 三段：前端 / 后端 / 数据库（业务语言）
cols=[('给 PMC 用的网页',TEAL,'一个上传按钮 + 一张投产计划预览\n大文件 10 分钟超时 + 错误兜底\n拆月任务进度轮询，不用干等'),
('后端做的事',AMBER,'解析 8 类源 Sheet 入库\n一键生成多 Sheet + 公式 + 折叠\n拆月成周、风险料号、备注回写'),
('数据沉淀',SLATE,'9 张业务表，按人隔离\n重传先清旧再写新，不脏不乱\n历史可追溯，跨人可协作')]
x=Inches(0.7); cw=Inches(3.93); ch=Inches(3.5); cy=Inches(3.45)
for title,fg,body in cols:
    mini_card(s,x,cy,cw,ch,title,body,accent=fg)
    x+=cw+Inches(0.13)
