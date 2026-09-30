# -*- coding: utf-8 -*-
from v3 import *

# ============ 8. 模板宏功能详解 (1) 瓶颈/到料/库存 ============
s=prs.slides.add_slide(BLANK)
base(s)
page_header(s,'04  模板库','模板宏功能详解 (1) · 瓶颈 / 到料 / 库存','每个 xlsm 里 VBA 宏帮业务做的事')
items=[('相干瓶颈汇总模板.xlsm','GenBottleneck · 117KB · 141 过程',
 '按产品原表一键生成「瓶颈汇总」；动态抓取含 ITLA/200G/400G/800G/0.8T/1.6T/3.2T 的产品表，新增机种无需改宏；支持从汇总反生成清单、折叠布局还原。',AMBER),
('瓶颈表_一键导入.xlsm','modImportArrival · 25KB · 28 过程',
 '一键把「到料明细-结果」导入各产品 Sheet 的到料计划行；时间对齐逻辑对齐 SMT 模板，支持月/周/区间/TBD 多种周期头解析。',CYAN),
('关键性物料明细.xlsm','FillArrivalPlan · 57KB · 73 过程',
 '从瓶颈表各项目 Sheet 的到料计划行生成本书「到料计划」；一键填入瓶颈汇总；支持上传路径记忆、按日期键排序、统一日期标签。',CYAN),
('SMT瓶颈订单看板_RD+量产到料模板.xlsm','modRDArrival · 71KB · 59 过程',
 '一键执行：上传看板导入历史 + 追加 RD 新组 + 构建到料结果 + PCB 聚合；支持删除旧追加、F 列合并、内存排序。',AMBER),
('RD物料库存数据模板2026_一键版.xlsm','modRDInventory · 75KB · 101 过程',
 '一键导入 SAP / MES / Icord / 临时PO / PIC / 库位归属 多个数据源，自动重建库存模板结构并生成；带文件记忆和帮助页。',CYAN),
('填充.xlsm','ModFillNA · 6KB · 6 过程',
 '粘贴数据后一键生成结果，按黄行绿列规则填充辅助列；轻量辅助工具。',INDIGO)]
x=Inches(0.7); y=Inches(2.2); cw=Inches(6.05); ch=Inches(1.5)
for i,(name,meta,desc,fg) in enumerate(items):
    cx=x+(i%2)*(cw+Inches(0.15)); cy=y+(i//2)*(ch+Inches(0.13))
    card(s,cx,cy,cw,ch,accent=fg)
    text(s,cx+Inches(0.3),cy+Inches(0.12),cw-Inches(0.5),Inches(0.35),name,size=12,color=INK,bold=True)
    text(s,cx+Inches(0.3),cy+Inches(0.42),cw-Inches(0.5),Inches(0.25),meta,size=9,color=fg,bold=True)
    text(s,cx+Inches(0.3),cy+Inches(0.7),cw-Inches(0.5),Inches(0.75),desc,size=10,color=SLATE,space=3)

# ============ 9. 模板宏功能详解 (2) RD需求/下单/测算 ============
s=prs.slides.add_slide(BLANK)
base(s)
page_header(s,'04  模板库','模板宏功能详解 (2) · RD 需求 / 下单 / 测算','每个 xlsm 里 VBA 宏帮业务做的事')
items=[('RD SMT总需求模版 9.11.xlsm','modRDChipSummary + modKeyMaterial · 129KB',
 '两个宏：①生成芯片汇总（按物料类型过滤、按日期轴汇总、缺口公式、负数红、替代组合并）；②生成关键物料（按清单从需求汇总生成关键物料表并回填库存）。',CYAN),
('RD_chip8.28.xlsm','modRDChipSummary · 59KB · 51 过程',
 'RD chip 类需求一键汇总：识别日期列、执行汇总、缺口公式、负数红色格式、替代组身份合并、迁移替代组成员。',CYAN),
('SmallIC 策略备料 RD26.8.26.xlsm','modRDTop3 · 18KB · 9 过程',
 '更新研发 TOP3、重建缺口分配、按 RD 组着色、创建说明页；SmallIC 策略备料专用。',AMBER),
('SMT下单核算模板26.8.31.xlsm','mod一键生成 · 19KB · 5 过程',
 '一键生成下单核算：按列写公式 + 写 iCord 行；轻量一键执行。',AMBER),
('27年测算 Laser&DSP分配版本 0903.xlsm','modMergeLaserDsp · 25KB · 34 过程',
 '一键合并 Laser / DSP 两套分配版本，按组比对、填最小值行、高亮差异行，方便选版本。',INDIGO),
('COC_CB_Tool.xlsm','modCocCbFormula · 17KB · 28 过程',
 'COC/CB 公式工具：按周期列批量更新 COC DP 公式，带控制面板；自动识别周/月头、校验 4 周有效性。',INDIGO),
('项目BOM导出数据模板.xlsm','模块1 · 14KB · 13 过程',
 '一键生成展 BOM 去重版：支持任意 Sheet 名、真正合并单元格 + 完美筛选、同层级组去重。',INDIGO)]
x=Inches(0.7); y=Inches(2.2); cw=Inches(6.05); ch=Inches(1.5)
# 7 个：3 行 (2+2+3)
for i,(name,meta,desc,fg) in enumerate(items):
    cx=x+(i%2)*(cw+Inches(0.15)); cy=y+(i//2)*(ch+Inches(0.13))
    card(s,cx,cy,cw,ch,accent=fg)
    text(s,cx+Inches(0.3),cy+Inches(0.12),cw-Inches(0.5),Inches(0.35),name,size=12,color=INK,bold=True)
    text(s,cx+Inches(0.3),cy+Inches(0.42),cw-Inches(0.5),Inches(0.25),meta,size=9,color=fg,bold=True)
    text(s,cx+Inches(0.3),cy+Inches(0.7),cw-Inches(0.5),Inches(0.75),desc,size=10,color=SLATE,space=3)

# ============ 10. 阶段成果与后续 ============
s=prs.slides.add_slide(BLANK)
base(s)
page_header(s,'05  成果与后续','阶段成果与后续','量化成果 · 下一步计划')
text(s,Inches(0.7),Inches(2.25),Inches(6),Inches(0.4),'阶段成果',size=16,color=CYAN,bold=True)
list_items(s,Inches(0.7),Inches(2.8),Inches(6.0),Inches(3.8),[
 '打通瓶颈明细「上传 → 入库 → 一键导出」全链路，PMC 月度做表从 1~3 小时降到分钟级。',
 '沉淀 13 个带宏业务模板 + 3D 看板 + 库存模板集，形成可复用的生产侧工具库。',
 '后端独立完成 90+ Java 类，掌握 POI / SXSSF / OOXML 直改、批量入库、存储过程。',
 '前端掌握大文件上传/下载、轮询、错误兜底，以及看板与查询页字段共用规约。'],size=12,gap=10,marker='▸',mcolor=CYAN)
text(s,Inches(7.1),Inches(2.25),Inches(6),Inches(0.4),'后续计划',size=16,color=AMBER,bold=True)
list_items(s,Inches(7.1),Inches(2.8),Inches(5.6),Inches(3.8),[
 '完善 pvaProdDemandPlan：投产需求计划 Beta~Ramp / 良率 / 投产明细端到端。',
 '瓶颈明细接入更多机种模板，沉淀通用导入解析框架，减少新模板适配成本。',
 '3D 看板接入实时数据刷新，优化下钻交互与移动端适配。'],size=12,gap=10,marker='▸',mcolor=AMBER)

# ============ 11. 结尾 ============
s=prs.slides.add_slide(BLANK)
base(s)
holograph(s,Inches(11.0),Inches(2.6),Inches(2.4),CYAN,1.0)
holograph(s,Inches(11.0),Inches(2.6),Inches(1.2),CYAN2,0.75)
dot_grid(s,Inches(9.8),Inches(5.2),12,6,gap=Inches(0.28))
rect(s,Inches(0.7),Inches(0.85),Inches(0.32),Inches(0.06),CYAN)
text(s,Inches(0.7),Inches(0.95),Inches(8),Inches(0.4),'THANKS',size=11,color=CYAN,bold=True)
conn(s,Inches(0.7),Inches(2.9),Inches(2.0),Inches(2.9),CYAN,2.0)
text(s,Inches(0.7),Inches(3.05),Inches(11),Inches(1.2),'谢 谢 聆 听',size=54,color=INK,bold=True)
text(s,Inches(0.7),Inches(4.4),Inches(11),Inches(0.5),'恳请各位前辈批评指正',size=18,color=SLATE)
conn(s,Inches(0.7),Inches(6.7),Inches(12.63),Inches(6.7),HAIR,0.75)
text(s,Inches(0.7),Inches(6.85),Inches(6),Inches(0.3),'新人阶段汇报  ·  2026.09',size=9,color=MUTED)

import os
out=r'D:\新\新人阶段汇报_v4.pptx'
prs.save(out)
print('SAVED:',out)
