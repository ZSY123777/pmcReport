# -*- coding: utf-8 -*-
from ppt_part3 import *

# 9. D:\新 模板库
s=prs.slides.add_slide(BLANK)
header(s,'05  D:\\新 模板库功能盘点','Template Library','09')
text(s,Inches(0.6),Inches(1.3),Inches(12),Inches(0.5),'13 个 xlsm 业务模板 + 3D 看板 + RD 库存模板集',size=14,color=GRAY)
rect(s,Inches(0.5),Inches(1.9),Inches(7.6),Inches(5.2),LGRAY)
rect(s,Inches(0.5),Inches(1.9),Inches(7.6),Inches(0.45),NAVY)
text(s,Inches(0.7),Inches(1.95),Inches(7),Inches(0.4),'业务模板（xlsm）',size=14,color=WHITE,bold=True)
tpl=['瓶颈表_一键导入 — 瓶颈明细主入口','相干瓶颈汇总模板 — 瓶颈汇总输出','SMT瓶颈订单看板_RD+量产到料模板 — 一键执行',
'RD SMT总需求模版 9.11 — RD 需求汇总','RD_chip8.28 — chip 类需求','SmallIC 策略备料 RD26.8.26 — 备料策略',
'SMT下单核算模板26.8.31 — 下单核算','27年测算 Laser&DSP分配版本 0903 — 比对合并','COC_CB_Tool — COC 工具',
'关键性物料明细 — 关键物料','项目BOM导出数据模板 — BOM 导出','填充 — 辅助填充','RD物料库存数据模板2026_一键版 — 库存一键']
bullets(s,Inches(0.7),Inches(2.45),Inches(7.3),Inches(4.6),tpl,size=11,color=NAVY,gap=1)
rect(s,Inches(8.3),Inches(1.9),Inches(4.6),Inches(2.5),LPURPLE)
rect(s,Inches(8.3),Inches(1.9),Inches(4.6),Inches(0.45),PURPLE)
text(s,Inches(8.5),Inches(1.95),Inches(4),Inches(0.4),'pvaDashboard 3D 看板',size=14,color=WHITE,bold=True)
bullets(s,Inches(8.5),Inches(2.5),Inches(4.2),Inches(1.9),['ReportOrbit3d 地球轨道布局','DashboardKpiHub KPI 集聚','DashboardDockPanel 模块下钻','3 套主题：3D / Light / SciFi'],size=11,color=NAVY,gap=2)
rect(s,Inches(8.3),Inches(4.6),Inches(4.6),Inches(2.5),YELLOW)
rect(s,Inches(8.3),Inches(4.6),Inches(4.6),Inches(0.45),AMBER)
text(s,Inches(8.5),Inches(4.65),Inches(4),Inches(0.4),'RD 物料库存数据模板集',size=14,color=WHITE,bold=True)
bullets(s,Inches(8.5),Inches(5.2),Inches(4.2),Inches(1.9),['RD库存一键版.bas 一键脚本','SAP / MES 数据源','PIC 待交付、临时料号待交付','库位归属、_inspect 调试产物'],size=11,color=NAVY,gap=2)

# 10. 阶段收获
s=prs.slides.add_slide(BLANK)
header(s,'06  阶段收获与后续计划','Summary & Next','10')
text(s,Inches(0.6),Inches(1.3),Inches(6),Inches(0.5),'阶段收获',size=18,color=GREEN,bold=True)
bullets(s,Inches(0.7),Inches(1.85),Inches(6),Inches(3.5),[
 '打通「Excel 上传 → 入库 → 一键导出」全链路，PMC 月度瓶颈表从手工 1~3 小时降到分钟级。',
 '独立完成 90+ Java 类的后端模块，掌握 POI / SXSSF / OOXML 直改、JdbcTemplate 批量、SQL Server 存储过程。',
 '前端掌握 Vue + Element Plus 大文件上传/下载、轮询、错误兜底；学会看板与查询页字段共用规约。',
 '沉淀 13 个业务模板 + 3D 看板 + 库存模板集，形成可复用的生产侧工具库。'],size=13)
text(s,Inches(7.0),Inches(1.3),Inches(6),Inches(0.5),'踩过的坑',size=18,color=RED,bold=True)
bullets(s,Inches(7.1),Inches(1.85),Inches(6),Inches(3.5),[
 'Excel 表头漂移 / 合并单元格导致列错位 → 用 BnSourceCols 兼容定位。',
 '大文件导出 OOM → 改 SXSSF + 流式打包 + 各阶段耗时埋点定位。',
 '备注绑绝对行重传后错位 → 改成 Sheet+料号+块内行号回写。',
 '看板与查询页字段不一致 → 抽共用 analysisFields.js / versions.js。'],size=13)
text(s,Inches(0.6),Inches(5.4),Inches(12),Inches(0.5),'后续计划',size=18,color=BLUE,bold=True)
bullets(s,Inches(0.7),Inches(5.95),Inches(12),Inches(1.5),[
 '继续完善 pvaProdDemandPlan（投产需求计划 Beta~Ramp / 良率 / 投产明细）端到端流程。',
 '瓶颈明细接入更多机种模板，沉淀通用导入解析框架，减少新模板适配成本。',
 '3D 看板接入实时数据刷新，优化下钻交互与移动端适配。'],size=13)

# 11. 结尾
s=prs.slides.add_slide(BLANK)
rect(s,0,0,SW,SH,NAVY)
rect(s,0,Inches(3.4),SW,Inches(0.08),BLUE)
text(s,Inches(1),Inches(2.6),Inches(11),Inches(1.0),'谢谢聆听',size=54,color=WHITE,bold=True,align=PP_ALIGN.CENTER)
text(s,Inches(1),Inches(3.7),Inches(11),Inches(0.6),'恳请各位前辈批评指正',size=20,color=INDIGO,align=PP_ALIGN.CENTER)

import os
out=r'D:\新\新人阶段汇报.pptx'
prs.save(out)
print('SAVED:',out)
