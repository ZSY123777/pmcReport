# -*- coding: utf-8 -*-
from t3 import *

# ============ 9. 扉页 04 ============
section_divider('04','D:\\新 模板库盘点','Template Library — 13 模板 · 3D 看板 · 库存集')

# ============ 10. 模板库 ============
s=prs.slides.add_slide(BLANK)
base(s)
content_header(s,'04','D:\\新 模板库功能盘点','13 个 xlsm 业务模板 + 3D 看板 + RD 库存模板集')
# 顶部 3 个统计卡
stat_card(s,Inches(0.6),Inches(1.8),Inches(3.95),Inches(1.35),'13','业务模板 xlsm',color=PRIMARY)
stat_card(s,Inches(4.7),Inches(1.8),Inches(3.95),Inches(1.35),'1','3D 看板 pvaDashboard',color=ACCENT)
stat_card(s,Inches(8.78),Inches(1.8),Inches(3.95),Inches(1.35),'10+','RD 库存数据模板',color=INK)
# 左：业务模板列表
card(s,Inches(0.6),Inches(3.35),Inches(7.45),Inches(3.45),accent=PRIMARY)
text(s,Inches(0.9),Inches(3.5),Inches(7),Inches(0.4),'业务模板（xlsm）',size=14,color=PRIMARY,bold=True)
tpl=['瓶颈表_一键导入 · 瓶颈明细主入口','相干瓶颈汇总模板 · 瓶颈汇总输出',
'SMT瓶颈订单看板_RD+量产到料 · 一键执行','RD SMT总需求模版 · RD 需求汇总',
'RD_chip · chip 类需求','SmallIC 策略备料 · 备料策略',
'SMT下单核算模板 · 下单核算','27年测算 Laser&DSP分配 · 比对合并',
'COC_CB_Tool · COC 工具','关键性物料明细 · 关键物料',
'项目BOM导出数据模板 · BOM 导出','填充 · 辅助填充',
'RD物料库存数据模板2026_一键版 · 库存一键']
# 双列排版
left=tpl[:7]; right=tpl[7:]
yy=Inches(4.0)
for it in left:
    oval(s,Inches(0.95),yy+Inches(0.05),Inches(0.12),Inches(0.12),PRIMARY)
    text(s,Inches(1.2),yy-Inches(0.05),Inches(3.4),Inches(0.4),it,size=10,color=INK)
    yy+=Inches(0.38)
yy=Inches(4.0)
for it in right:
    oval(s,Inches(4.55),yy+Inches(0.05),Inches(0.12),Inches(0.12),PRIMARY)
    text(s,Inches(4.8),yy-Inches(0.05),Inches(3.2),Inches(0.4),it,size=10,color=INK)
    yy+=Inches(0.38)
# 右上：3D 看板
card(s,Inches(8.25),Inches(3.35),Inches(4.48),Inches(1.65),accent=ACCENT)
text(s,Inches(8.55),Inches(3.5),Inches(4),Inches(0.4),'pvaDashboard 3D 看板',size=13,color=ACCENT,bold=True)
bullets(s,Inches(8.55),Inches(3.95),Inches(4.0),Inches(1.0),[
 '地球轨道布局展示模块','KPI 集聚 + 模块下钻','3 套主题：3D / Light / SciFi'],
 size=10,color=INK,gap=2,marker='·',mcolor=ACCENT)
# 右下：库存集
card(s,Inches(8.25),Inches(5.15),Inches(4.48),Inches(1.65),accent=PRIMARY)
text(s,Inches(8.55),Inches(5.3),Inches(4),Inches(0.4),'RD 物料库存数据模板集',size=13,color=PRIMARY,bold=True)
bullets(s,Inches(8.55),Inches(5.75),Inches(4.0),Inches(1.0),[
 'RD库存一键版.bas 脚本','SAP / MES 数据源','库位归属 + 调试产物'],
 size=10,color=INK,gap=2,marker='·',mcolor=PRIMARY)
footer(s)

# ============ 11. 扉页 05 ============
section_divider('05','阶段收获与后续','Summary & Next — 成长 · 踩坑 · 下一步')

# ============ 12. 阶段收获 ============
s=prs.slides.add_slide(BLANK)
base(s)
content_header(s,'05','阶段收获与后续','成长 · 踩坑 · 下一步')
# 左：收获
card(s,Inches(0.6),Inches(1.85),Inches(6.05),Inches(3.55),accent=PRIMARY)
text(s,Inches(0.9),Inches(2.05),Inches(5.5),Inches(0.4),'阶段收获',size=16,color=PRIMARY,bold=True)
bullets(s,Inches(0.9),Inches(2.6),Inches(5.5),Inches(2.7),[
 '打通「上传 → 入库 → 导出」全链路，月度瓶颈表从手工 1~3 小时降到分钟级。',
 '掌握 POI / SXSSF / OOXML 直改、JdbcTemplate 批量、SQL Server 存储过程。',
 '前端学会大文件上传/下载、轮询、错误兜底，以及看板与查询页字段共用规约。'],size=12,color=INK,gap=10,marker='—',mcolor=PRIMARY)
# 右：踩坑
card(s,Inches(6.85),Inches(1.85),Inches(5.88),Inches(3.55),accent=ACCENT)
text(s,Inches(7.15),Inches(2.05),Inches(5.5),Inches(0.4),'踩过的坑',size=16,color=ACCENT,bold=True)
bullets(s,Inches(7.15),Inches(2.6),Inches(5.4),Inches(2.7),[
 'Excel 表头漂移 / 合并单元格导致列错位 → 兼容定位解决。',
 '大文件导出 OOM → 改 SXSSF + 流式打包 + 耗时埋点定位。',
 '备注绑绝对行重传后错位 → 改成 Sheet+料号+块内行号回写。'],size=12,color=INK,gap=10,marker='—',mcolor=ACCENT)
# 下：后续计划 宽条
card(s,Inches(0.6),Inches(5.6),Inches(12.13),Inches(1.2),accent=INK)
text(s,Inches(0.9),Inches(5.75),Inches(11.5),Inches(0.4),'后续计划',size=15,color=INK,bold=True)
bullets(s,Inches(0.9),Inches(6.2),Inches(11.5),Inches(0.55),[
 '完善 pvaProdDemandPlan（投产需求计划 Beta~Ramp / 良率 / 投产明细）端到端流程；沉淀通用导入解析框架；3D 看板接入实时数据刷新。'],
 size=12,color=INK,gap=2,marker='·',mcolor=INK)
footer(s)

# ============ 13. 结尾 ============
s=prs.slides.add_slide(BLANK)
rect(s,0,0,SW,SH,PRIMARY)
oval(s,Inches(9.8),Inches(-1.6),Inches(5.5),Inches(5.5),PRIME2)
oval(s,Inches(11.0),Inches(3.6),Inches(3.2),Inches(3.2),RGBColor(0x16,0x3A,0x2C))
rect(s,Inches(0.9),Inches(2.7),Inches(0.7),Inches(0.08),ACCENT)
text(s,Inches(0.9),Inches(2.95),Inches(11),Inches(1.2),'谢 谢 聆 听',size=54,color=WHITE,bold=True)
connector(s,Inches(0.95),Inches(4.4),Inches(5.5),Inches(4.4),RGBColor(0x3A,0x6B,0x5A),1.5)
text(s,Inches(0.9),Inches(4.6),Inches(11),Inches(0.5),'恳请各位前辈批评指正',size=18,color=RGBColor(0xC7,0xD2,0xFE))
text(s,Inches(0.9),Inches(6.7),Inches(6),Inches(0.3),'新人阶段汇报  ·  2026.09',size=10,color=RGBColor(0x9C,0xA3,0xAF))

import os
out=r'D:\新\新人阶段汇报.pptx'
prs.save(out)
print('SAVED:',out)
