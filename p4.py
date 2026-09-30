# -*- coding: utf-8 -*-
from p3 import *

# ============ 7. D:\新 模板库 ============
s=prs.slides.add_slide(BLANK)
bg(s)
num_label(s,Inches(0.9),Inches(0.6),'04')
text(s,Inches(2.0),Inches(0.75),Inches(10),Inches(0.5),'D:\\新 模板库盘点',size=26,color=INK,bold=True)
text(s,Inches(2.0),Inches(1.3),Inches(10),Inches(0.35),'13 个业务模板 · 3D 看板 · RD 库存模板集',size=11,color=MUTED)
line(s,Inches(0.95),Inches(1.85),Inches(12.4),Inches(1.85),LGRAY,1.0)

# 左：业务模板
rrect(s,Inches(0.95),Inches(2.15),Inches(7.4),Inches(4.9),WHITE,line=LGRAY,lw=1.0)
rect(s,Inches(0.95),Inches(2.15),Inches(0.12),Inches(4.9),GREEN)
text(s,Inches(1.25),Inches(2.3),Inches(7),Inches(0.4),'业务模板（xlsm）',size=15,color=GREEN,bold=True)
tpl=['瓶颈表_一键导入 · 瓶颈明细主入口','相干瓶颈汇总模板 · 瓶颈汇总输出',
'SMT瓶颈订单看板_RD+量产到料 · 一键执行','RD SMT总需求模版 · RD 需求汇总',
'RD_chip · chip 类需求','SmallIC 策略备料 · 备料策略',
'SMT下单核算模板 · 下单核算','27年测算 Laser&DSP分配 · 比对合并',
'COC_CB_Tool · COC 工具','关键性物料明细 · 关键物料',
'项目BOM导出数据模板 · BOM 导出','填充 · 辅助填充',
'RD物料库存数据模板2026_一键版 · 库存一键']
bullets(s,Inches(1.25),Inches(2.8),Inches(7.0),Inches(4.2),tpl,size=11,color=INK,gap=3,marker='·')

# 右上：3D 看板
rrect(s,Inches(8.5),Inches(2.15),Inches(3.9),Inches(2.35),WHITE,line=LGRAY,lw=1.0)
rect(s,Inches(8.5),Inches(2.15),Inches(0.12),Inches(2.35),ORANGE)
text(s,Inches(8.8),Inches(2.3),Inches(3.5),Inches(0.4),'pvaDashboard 3D 看板',size=14,color=ORANGE,bold=True)
bullets(s,Inches(8.8),Inches(2.8),Inches(3.4),Inches(1.7),[
 '地球轨道布局展示模块',
 'KPI 集聚 + 模块下钻',
 '3 套主题：3D / Light / SciFi'],size=11,color=INK,gap=4,marker='·')

# 右下：库存模板集
rrect(s,Inches(8.5),Inches(4.7),Inches(3.9),Inches(2.35),WHITE,line=LGRAY,lw=1.0)
rect(s,Inches(8.5),Inches(4.7),Inches(0.12),Inches(2.35),GREEN)
text(s,Inches(8.8),Inches(4.85),Inches(3.5),Inches(0.4),'RD 库存数据模板集',size=14,color=GREEN,bold=True)
bullets(s,Inches(8.8),Inches(5.35),Inches(3.4),Inches(1.7),[
 'RD库存一键版.bas 脚本',
 'SAP / MES 数据源',
 '库位归属 + 调试产物'],size=11,color=INK,gap=4,marker='·')

# ============ 8. 阶段收获 ============
s=prs.slides.add_slide(BLANK)
bg(s)
num_label(s,Inches(0.9),Inches(0.6),'05')
text(s,Inches(2.0),Inches(0.75),Inches(10),Inches(0.5),'阶段收获与后续',size=26,color=INK,bold=True)
text(s,Inches(2.0),Inches(1.3),Inches(10),Inches(0.35),'成长 · 踩坑 · 下一步',size=11,color=MUTED)
line(s,Inches(0.95),Inches(1.85),Inches(12.4),Inches(1.85),LGRAY,1.0)

# 收获
rrect(s,Inches(0.95),Inches(2.15),Inches(5.7),Inches(3.4),WHITE,line=LGRAY,lw=1.0)
rect(s,Inches(0.95),Inches(2.15),Inches(0.12),Inches(3.4),GREEN)
text(s,Inches(1.25),Inches(2.3),Inches(5),Inches(0.4),'阶段收获',size=15,color=GREEN,bold=True)
bullets(s,Inches(1.25),Inches(2.85),Inches(5.2),Inches(2.6),[
 '打通「上传 → 入库 → 导出」全链路，月度瓶颈表从手工 1~3 小时降到分钟级。',
 '掌握 POI / SXSSF / OOXML 直改、JdbcTemplate 批量、SQL Server 存储过程。',
 '前端学会大文件上传/下载、轮询、错误兜底，以及看板与查询页字段共用规约。'],size=12,color=INK,gap=7)

# 踩坑
rrect(s,Inches(6.85),Inches(2.15),Inches(5.55),Inches(3.4),WHITE,line=LGRAY,lw=1.0)
rect(s,Inches(6.85),Inches(2.15),Inches(0.12),Inches(3.4),ORANGE)
text(s,Inches(7.15),Inches(2.3),Inches(5),Inches(0.4),'踩过的坑',size=15,color=ORANGE,bold=True)
bullets(s,Inches(7.15),Inches(2.85),Inches(5.1),Inches(2.6),[
 'Excel 表头漂移 / 合并单元格导致列错位 → 兼容定位解决。',
 '大文件导出 OOM → 改 SXSSF + 流式打包 + 耗时埋点定位。',
 '备注绑绝对行重传后错位 → 改成 Sheet+料号+块内行号回写。'],size=12,color=INK,gap=7)

# 后续
rrect(s,Inches(0.95),Inches(5.75),Inches(11.45),Inches(1.3),LGREEN,line=None,lw=1.0)
text(s,Inches(1.25),Inches(5.9),Inches(11),Inches(0.4),'后续计划',size=15,color=GREEN,bold=True)
bullets(s,Inches(1.25),Inches(6.35),Inches(11.0),Inches(0.7),[
 '完善 pvaProdDemandPlan（投产需求计划 Beta~Ramp / 良率 / 投产明细）端到端流程；沉淀通用导入解析框架；3D 看板接入实时数据刷新。'],size=12,color=INK,gap=4,marker='·')

# ============ 9. 结尾 ============
s=prs.slides.add_slide(BLANK)
bg(s)
rect(s,0,0,SW,Inches(0.18),GREEN)
rect(s,0,Inches(0.18),Inches(4.5),Inches(0.06),ORANGE)
text(s,Inches(1),Inches(2.9),Inches(11.3),Inches(1.2),'谢 谢 聆 听',size=54,color=INK,bold=True,align=PP_ALIGN.CENTER)
line(s,Inches(5.5),Inches(4.3),Inches(7.8),Inches(4.3),ORANGE,1.5)
text(s,Inches(1),Inches(4.5),Inches(11.3),Inches(0.5),'恳请各位前辈批评指正',size=18,color=GRAY,align=PP_ALIGN.CENTER)
rect(s,Inches(11.6),Inches(5.8),Inches(1.2),Inches(1.2),LGREEN)
rect(s,Inches(12.0),Inches(6.2),Inches(0.5),Inches(0.5),ORANGE)

import os
out=r'D:\新\新人阶段汇报.pptx'
prs.save(out)
print('SAVED:',out)
