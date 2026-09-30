# -*- coding: utf-8 -*-
from v2 import *

# ============ 5. Excel 成品详细 ============
s=prs.slides.add_slide(BLANK)
base(s)
page_header(s,'02  我做了什么','Excel 成品长什么样','一份 Excel 一次输出：汇总 + 风险 + 各机种明细，带公式 / 备注 / 折叠')

# 左：Sheet 清单
text(s,Inches(0.7),Inches(2.2),Inches(6),Inches(0.4),'一次导出包含 11 类 Sheet',size=15,color=CYAN,bold=True)
sheets=[('需求汇总','按机种 / 料号汇总各周期需求量',CYAN),
('瓶颈汇总（风险料号）','只列有风险的料号，整行红色标识',AMBER),
('各机种 Sheet（多个）','按投产计划 C 列自动生成，名一一对应',CYAN),
('大替代组','记录替代料号分组，供机种 Sheet 引用',INDIGO),
('投产计划','工厂/机种/制程/Sheet名 + 各周期量',INDIGO),
('BOM清单','机种 BOM 料号、用量、报废率、供应商',INDIGO),
('物料主数据','料号、品类、采购组、MRP、最小起订',INDIGO),
('RD需求','RD 需求明细 + 各周期量（周量来源）',INDIGO),
('库存 / 库存禁用','MES 库存、SAP 库存、禁用批次',INDIGO),
('到料计划','各料号各周期到料量',INDIGO),
('库位归属','库位与部门归属',INDIGO)]
yy=Inches(2.7)
for name,desc,fg in sheets:
    oval(s,Inches(0.75),yy+Inches(0.06),Inches(0.13),Inches(0.13),fg)
    text(s,Inches(1.05),yy-Inches(0.03),Inches(2.5),Inches(0.4),name,size=11,color=INK,bold=True)
    text(s,Inches(3.6),yy-Inches(0.03),Inches(3.6),Inches(0.4),desc,size=10,color=SLATE)
    yy+=Inches(0.39)

# 右：机种 Sheet 结构
text(s,Inches(7.5),Inches(2.2),Inches(6),Inches(0.4),'每个机种 Sheet 里有什么',size=15,color=AMBER,bold=True)
card(s,Inches(7.5),Inches(2.7),Inches(5.15),Inches(4.15),accent=AMBER)
items=[('按 BOM 料号分块（5 行/块）','主料 + 其他机种 / 到料计划 / 投产缺口 / 订单缺口，替代组整块呈现'),
('周期列公式自动算','缺口=需求-到料-库存、OPO/WIP 用公式落到单元格，改数自动重算'),
('备注按 Sheet+料号+块内行回写','表头漂移也不丢；供应商备注一并带回，重传不覆盖'),
('折叠分组保留','替代组 / 制程分组保留折叠，看汇总可收起明细'),
('风险料号红色高亮','瓶颈汇总里风险料号整行红，一眼定位'),
('拆月成周','月列自动拆 4 周，周量来自 RD 需求汇总页，前 3 周空、第 4 周落月量')]
yy=Inches(2.9)
for t,d in items:
    text(s,Inches(7.8),yy,Inches(4.8),Inches(0.3),t,size=11,color=AMBER,bold=True)
    text(s,Inches(7.8),yy+Inches(0.26),Inches(4.8),Inches(0.45),d,size=10,color=SLATE)
    yy+=Inches(0.64)

# ============ 6. 业务价值 ============
s=prs.slides.add_slide(BLANK)
base(s)
page_header(s,'03  业务价值','解决了什么问题','从手工活到一键出表，PMC 月度瓶颈分析四个方面的改善')
cards=[('效率','1~3 小时 → 分钟级','上传 Excel 一键导出，月度瓶颈表从手工拼表降到分钟级，PMC 解放重复劳动。',CYAN),
('质量','公式自动算 · 不再手抖','缺口 / 到料 / 库存全部公式落地，改数自动重算，告别复制粘贴错位。',AMBER),
('协作','备注回写 · 不再拷文件','替代组、到料计划、备注按 Sheet+料号回写，多人上传不互相覆盖，历史可追溯。',CYAN),
('沉淀','数据入库 · 可复盘','9 张业务表按人隔离 + 批次管理，历史数据留底，随时复盘和对比版本。',AMBER)]
x=Inches(0.7); y=Inches(2.25); cw=Inches(5.95); ch=Inches(2.25)
for i,(big,label,desc,accent) in enumerate(cards):
    cx=x+(i%2)*(cw+Inches(0.15)); cy=y+(i//2)*(ch+Inches(0.2))
    card(s,cx,cy,cw,ch,accent=accent)
    text(s,cx+Inches(0.3),cy+Inches(0.18),Inches(3),Inches(0.4),big,size=12,color=accent,bold=True)
    text(s,cx+Inches(0.3),cy+Inches(0.55),Inches(5.3),Inches(0.5),label,size=18,color=INK,bold=True)
    text(s,cx+Inches(0.3),cy+Inches(1.1),Inches(5.3),Inches(1.0),desc,size=11,color=SLATE,space=4)

# ============ 7. D:\新 模板库总览 ============
s=prs.slides.add_slide(BLANK)
base(s)
page_header(s,'04  模板库','D:\\新 模板库：统一管理','13 个带宏的业务模板 + 3D 看板 + RD 库存模板集，把零散工具集中管起来')
stat_card(s,Inches(0.7),Inches(2.2),Inches(3.9),Inches(1.5),'13','带宏业务模板','xlsm 一键导入 / 一键执行 / 一键生成',accent=CYAN)
stat_card(s,Inches(4.85),Inches(2.2),Inches(3.9),Inches(1.5),'1','3D 看板','pvaDashboard 地球轨道展示',accent=AMBER)
stat_card(s,Inches(9.0),Inches(2.2),Inches(3.6),Inches(1.5),'10+','库存模板集','RD 物料库存数据模板 + 数据源',accent=CYAN)
# 分类
text(s,Inches(0.7),Inches(4.05),Inches(6),Inches(0.4),'按业务环节分类',size=14,color=CYAN,bold=True)
list_items(s,Inches(0.7),Inches(4.55),Inches(6.0),Inches(2.5),[
 '瓶颈汇总：相干瓶颈汇总模板、瓶颈表_一键导入、关键性物料明细',
 'RD 需求汇总：RD SMT总需求模版、RD_chip、SmallIC 策略备料',
 'SMT 下单到料：SMT下单核算模板、SMT瓶颈订单看板',
 '测算与工具：27年测算 Laser&DSP、COC_CB_Tool、项目BOM导出、填充'],size=11,gap=7,marker='▸',mcolor=CYAN)
text(s,Inches(7.1),Inches(4.05),Inches(6),Inches(0.4),'看板 + 库存集',size=14,color=AMBER,bold=True)
list_items(s,Inches(7.1),Inches(4.55),Inches(5.6),Inches(2.5),[
 'pvaDashboard：3D 地球轨道 + KPI + 模块下钻',
 '3 套主题：3D / Light / SciFi',
 'RD 库存一键版.bas 脚本',
 'SAP / MES 数据源、库位归属、_inspect 调试产物'],size=11,gap=7,marker='▸',mcolor=AMBER)
