# -*- coding: utf-8 -*-
from u2 import *

# ============ 5. Excel 成品详细 ============
s=prs.slides.add_slide(BLANK)
base(s)
page_header(s,'02  我做了什么','Excel 成品长什么样','一份 Excel 一次性输出：汇总 + 风险 + 各机种明细，带公式 / 备注 / 折叠')

# 左：Sheet 清单
text(s,Inches(0.7),Inches(2.25),Inches(6),Inches(0.4),'一次导出包含的 Sheet',size=15,color=TEAL,bold=True)
sheets=[('需求汇总','按机种 / 料号汇总各周期需求量'),
('瓶颈汇总（风险料号）','只列有风险的料号，红色标识'),
('各机种 Sheet（多个）','按投产计划 C 列自动生成，名一一对应'),
('大替代组 / 投产计划 / BOM清单','源数据原样回显，便于核对'),
('物料主数据 / 库存 / 库存禁用','源数据原样回显'),
('到料计划 / 库位归属','源数据原样回显')]
yy=Inches(2.8)
for name,desc in sheets:
    oval(s,Inches(0.75),yy+Inches(0.07),Inches(0.14),Inches(0.14),TEAL)
    text(s,Inches(1.05),yy-Inches(0.02),Inches(2.6),Inches(0.4),name,size=12,color=INK,bold=True)
    text(s,Inches(3.7),yy-Inches(0.02),Inches(3.4),Inches(0.4),desc,size=10,color=SLATE)
    yy+=Inches(0.55)

# 右：机种 Sheet 结构示意
text(s,Inches(7.4),Inches(2.25),Inches(6),Inches(0.4),'每个机种 Sheet 里有什么',size=15,color=AMBER,bold=True)
# 结构卡
rrect(s,Inches(7.4),Inches(2.8),Inches(5.25),Inches(4.05),fill=WHITE,line=HAIR,lw=1.0,r=0.03)
rect(s,Inches(7.4),Inches(2.8),Inches(0.06),Inches(4.05),AMBER)
items=[('按 BOM 料号分块','每块 5 行：主料 + 其他机种 / 到料计划 / 投产缺口 / 订单缺口'),
('周期列自动算','缺口、到料、库存、OPO/WIP 用公式落到单元格，改数自动重算'),
('备注回写','按 Sheet + 料号 + 块内行号回写，表头漂移也不丢；供应商备注一并带回'),
('折叠分组','替代组 / 制程分组保留折叠，看汇总可收起明细'),
('风险高亮','风险料号整行红色，一眼定位'),
('拆月成周','月列自动拆 4 周，周量来自 RD 需求汇总页')]
yy=Inches(3.0)
for t,d in items:
    text(s,Inches(7.7),yy,Inches(4.8),Inches(0.3),t,size=11,color=AMBER,bold=True)
    text(s,Inches(7.7),yy+Inches(0.28),Inches(4.8),Inches(0.5),d,size=10,color=SLATE)
    yy+=Inches(0.62)

# ============ 6. 解决了什么问题 ============
s=prs.slides.add_slide(BLANK)
base(s)
page_header(s,'03  业务价值','解决了什么问题','从手工活到一键出表，PMC 月度瓶颈分析四个方面的改善')
cards=[('效率','1~3 小时 → 分钟级','上传 Excel 一键导出，月度瓶颈表从手工拼表降到分钟级，PMC 解放重复劳动。',TEAL),
('质量','公式自动算 · 不再手抖','缺口 / 到料 / 库存全部公式落地，改数自动重算，告别复制粘贴错位。',AMBER),
('协作','备注回写 · 不再拷文件','替代组、到料计划、备注按 Sheet+料号回写，多人上传不互相覆盖，历史可追溯。',TEAL),
('沉淀','数据入库 · 可复盘','9 张业务表按人隔离 + 批次管理，历史数据留底，随时复盘和对比版本。',AMBER)]
x=Inches(0.7); y=Inches(2.3); cw=Inches(5.95); ch=Inches(2.25)
for i,(big,label,desc,accent) in enumerate(cards):
    cx=x+(i%2)*(cw+Inches(0.15)); cy=y+(i//2)*(ch+Inches(0.2))
    rrect(s,cx,cy,cw,ch,fill=WHITE,line=HAIR,lw=1.0,r=0.03)
    rect(s,cx,cy,Inches(0.06),ch,accent)
    text(s,cx+Inches(0.3),cy+Inches(0.18),Inches(3),Inches(0.4),big,size=12,color=accent,bold=True)
    text(s,cx+Inches(0.3),cy+Inches(0.55),Inches(5.3),Inches(0.5),label,size=18,color=INK,bold=True)
    text(s,cx+Inches(0.3),cy+Inches(1.1),Inches(5.3),Inches(1.0),desc,size=11,color=SLATE,space=4)

# ============ 7. D:\新 模板库 ============
s=prs.slides.add_slide(BLANK)
base(s)
page_header(s,'04  模板库','D:\\新 模板库：统一管理','把零散的业务模板集中管起来，配套 3D 看板和库存模板集')
# 顶部 3 统计
value_card(s,Inches(0.7),Inches(2.25),Inches(3.9),Inches(1.5),'13','业务模板',  'xlsm 一键导入 / 一键执行模板',accent=TEAL)
value_card(s,Inches(4.85),Inches(2.25),Inches(3.9),Inches(1.5),'1','3D 看板',  'pvaDashboard 地球轨道展示',accent=AMBER)
value_card(s,Inches(9.0),Inches(2.25),Inches(3.6),Inches(1.5),'10+','库存模板集',  'RD 物料库存数据模板 + 数据源',accent=TEAL)
# 下方：模板分类
text(s,Inches(0.7),Inches(4.1),Inches(6),Inches(0.4),'业务模板（按用途）',size=14,color=TEAL,bold=True)
list_items(s,Inches(0.7),Inches(4.6),Inches(6.0),Inches(2.5),[
 '瓶颈明细：瓶颈表_一键导入、相干瓶颈汇总模板',
 'RD 需求：RD SMT总需求模版、RD_chip、SmallIC 策略备料',
 'SMT 下单：SMT下单核算模板、SMT瓶颈订单看板',
 '其他：COC_CB_Tool、关键性物料明细、项目BOM导出、填充'],size=11,gap=6,marker='·',mcolor=TEAL)
text(s,Inches(7.1),Inches(4.1),Inches(6),Inches(0.4),'看板 + 库存集',size=14,color=AMBER,bold=True)
list_items(s,Inches(7.1),Inches(4.6),Inches(5.6),Inches(2.5),[
 'pvaDashboard：3D 地球轨道 + KPI + 模块下钻',
 '3 套主题：3D / Light / SciFi',
 'RD 库存一键版.bas 脚本',
 'SAP / MES 数据源、库位归属、调试产物'],size=11,gap=6,marker='·',mcolor=AMBER)

# ============ 8. 阶段成果与后续 ============
s=prs.slides.add_slide(BLANK)
base(s)
page_header(s,'05  成果与后续','阶段成果与后续','量化成果 · 下一步计划')
# 左：成果
text(s,Inches(0.7),Inches(2.3),Inches(6),Inches(0.4),'阶段成果',size=16,color=TEAL,bold=True)
list_items(s,Inches(0.7),Inches(2.85),Inches(6.0),Inches(3.8),[
 '打通瓶颈明细「上传 → 入库 → 一键导出」全链路，PMC 月度做表从 1~3 小时降到分钟级。',
 '沉淀 13 个业务模板 + 3D 看板 + 库存模板集，形成可复用的生产侧工具库。',
 '后端独立完成 90+ Java 类，掌握 POI / SXSSF / OOXML 直改、批量入库、存储过程。',
 '前端掌握大文件上传/下载、轮询、错误兜底，以及看板与查询页字段共用规约。'],size=12,gap=10,marker='—',mcolor=TEAL)
# 右：后续
text(s,Inches(7.1),Inches(2.3),Inches(6),Inches(0.4),'后续计划',size=16,color=AMBER,bold=True)
list_items(s,Inches(7.1),Inches(2.85),Inches(5.6),Inches(3.8),[
 '完善 pvaProdDemandPlan：投产需求计划 Beta~Ramp / 良率 / 投产明细端到端。',
 '瓶颈明细接入更多机种模板，沉淀通用导入解析框架，减少新模板适配成本。',
 '3D 看板接入实时数据刷新，优化下钻交互与移动端适配。'],size=12,gap=10,marker='—',mcolor=AMBER)

# ============ 9. 结尾 ============
s=prs.slides.add_slide(BLANK)
base(s)
text(s,Inches(8.6),Inches(0.3),Inches(5),Inches(3),'26',size=320,color=WMTX,bold=True)
hair(s,Inches(0.7),Inches(2.9),Inches(2.0),Inches(2.9),TEAL,2.0)
text(s,Inches(0.7),Inches(3.05),Inches(11),Inches(1.2),'谢 谢 聆 听',size=54,color=INK,bold=True)
text(s,Inches(0.7),Inches(4.4),Inches(11),Inches(0.5),'恳请各位前辈批评指正',size=18,color=SLATE)
hair(s,Inches(0.7),Inches(6.0),Inches(12.63),Inches(6.0),HAIR,0.75)
text(s,Inches(0.7),Inches(6.15),Inches(6),Inches(0.3),'新人阶段汇报  ·  2026.09',size=10,color=MUTED)

import os
out=r'D:\新\新人阶段汇报_v2.pptx'
prs.save(out)
print('SAVED:',out)
