# -*- coding: utf-8 -*-
from p1 import *

# ============ 1. 封面 ============
s=prs.slides.add_slide(BLANK)
bg(s)
# 顶部细色带
rect(s,0,0,SW,Inches(0.18),GREEN)
rect(s,0,Inches(0.18),Inches(4.5),Inches(0.06),ORANGE)
# 左侧大字
text(s,Inches(0.9),Inches(2.0),Inches(9),Inches(0.5),'新人阶段汇报',size=20,color=ORANGE,bold=True)
text(s,Inches(0.9),Inches(2.6),Inches(11),Inches(1.4),'项目价值分析 · 瓶颈明细',size=48,color=INK,bold=True)
text(s,Inches(0.9),Inches(3.9),Inches(11),Inches(0.6),'与生产模板库建设',size=24,color=GREEN,bold=True)
# 分隔线
line(s,Inches(0.95),Inches(4.85),Inches(6.0),Inches(4.85),LGRAY,1.2)
# 底部信息
text(s,Inches(0.9),Inches(5.05),Inches(6),Inches(0.4),'汇报人：__________',size=14,color=GRAY)
text(s,Inches(0.9),Inches(5.5),Inches(6),Inches(0.4),'部　门：PMC 供应链系统组',size=14,color=GRAY)
text(s,Inches(0.9),Inches(5.95),Inches(6),Inches(0.4),'日　期：2026.09',size=14,color=GRAY)
# 右下装饰圆点
rect(s,Inches(11.6),Inches(5.8),Inches(1.2),Inches(1.2),LGREEN)
rect(s,Inches(12.0),Inches(6.2),Inches(0.5),Inches(0.5),ORANGE)

# ============ 2. 目录 ============
s=prs.slides.add_slide(BLANK)
bg(s)
text(s,Inches(0.9),Inches(0.7),Inches(8),Inches(0.6),'目  录',size=30,color=INK,bold=True)
text(s,Inches(0.9),Inches(1.25),Inches(8),Inches(0.4),'CONTENTS',size=12,color=MUTED)
line(s,Inches(0.95),Inches(1.75),Inches(12.4),Inches(1.75),LGRAY,1.0)
items=[('01','项目背景与角色','为什么做这件事'),
('02','瓶颈明细：做了什么','前端 · 后端 · 数据库 一条线打通'),
('03','瓶颈明细：怎么做的','导入 / 导出 / 拆月 / 风险 四个关键点'),
('04','D:\\新 模板库盘点','13 个模板 + 3D 看板 + 库存模板集'),
('05','阶段收获与后续','成长、踩坑、下一步')]
y=Inches(2.1)
for no,t,d in items:
    text(s,Inches(0.95),y,Inches(1.0),Inches(0.5),no,size=22,color=ORANGE,bold=True)
    text(s,Inches(2.0),y-Inches(0.02),Inches(8),Inches(0.4),t,size=17,color=INK,bold=True)
    text(s,Inches(2.0),y+Inches(0.36),Inches(9),Inches(0.35),d,size=12,color=GRAY)
    line(s,Inches(0.95),y+Inches(0.85),Inches(12.4),y+Inches(0.85),LGRAY,0.75)
    y+=Inches(0.95)

# ============ 3. 项目背景 ============
s=prs.slides.add_slide(BLANK)
bg(s)
num_label(s,Inches(0.9),Inches(0.6),'01')
text(s,Inches(2.0),Inches(0.75),Inches(10),Inches(0.5),'项目背景与角色',size=26,color=INK,bold=True)
text(s,Inches(2.0),Inches(1.3),Inches(10),Inches(0.35),'Background & Role',size=11,color=MUTED)
line(s,Inches(0.95),Inches(1.85),Inches(12.4),Inches(1.85),LGRAY,1.0)

# 左：痛点
rrect(s,Inches(0.95),Inches(2.15),Inches(5.7),Inches(4.9),WHITE,line=LGRAY,lw=1.0)
rect(s,Inches(0.95),Inches(2.15),Inches(0.12),Inches(4.9),ORANGE)
text(s,Inches(1.25),Inches(2.35),Inches(5),Inches(0.4),'业务痛点',size=16,color=ORANGE,bold=True)
bullets(s,Inches(1.25),Inches(2.95),Inches(5.2),Inches(4.0),[
 '每月手工拼「瓶颈明细」Excel，源数据 8 类、机种几十个，纯手工易错、耗 1~3 小时。',
 '没有数据沉淀：每次重传重算，备注、替代组、到料计划无法回写，协作靠拷文件。',
 '看板与查询页字段各写一套，规则对不上，分析汇总和看板数据经常不一致。'],size=13,color=INK,gap=10)

# 右：我的角色
rrect(s,Inches(6.85),Inches(2.15),Inches(5.55),Inches(4.9),WHITE,line=LGRAY,lw=1.0)
rect(s,Inches(6.85),Inches(2.15),Inches(0.12),Inches(4.9),GREEN)
text(s,Inches(7.15),Inches(2.35),Inches(5),Inches(0.4),'我的角色',size=16,color=GREEN,bold=True)
bullets(s,Inches(7.15),Inches(2.95),Inches(5.1),Inches(4.0),[
 '负责「项目价值分析 - 瓶颈明细」端到端：前端页面 + 后端服务 + 数据库。',
 '维护 D:\\新 下业务模板库：13 个 xlsm 模板 + 3D 看板 + 库存模板集。',
 '遵守仓库规约：看板与查询页共用字段配置，业务规则只在后端算一次。'],size=13,color=INK,gap=10)
