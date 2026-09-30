# -*- coding: utf-8 -*-
from t1 import *

# ============ 1. 封面 ============
s=prs.slides.add_slide(BLANK)
base(s)
# 右侧大色块装饰
rect(s,Inches(9.3),0,Inches(4.03),SH,PRIMARY)
oval(s,Inches(8.2),Inches(4.6),Inches(3.0),Inches(3.0),ACCENT)
oval(s,Inches(10.6),Inches(-1.2),Inches(3.6),Inches(3.6),PRIME2)
# 左上小标
rect(s,Inches(0.9),Inches(0.85),Inches(0.5),Inches(0.06),ACCENT)
text(s,Inches(0.9),Inches(0.95),Inches(8),Inches(0.4),'NEW EMPLOYEE  ·  STAGE REPORT',size=11,color=MUTED,bold=True)
# 主标题
text(s,Inches(0.9),Inches(2.2),Inches(8.5),Inches(0.6),'项目价值分析',size=20,color=ACCENT,bold=True)
text(s,Inches(0.9),Inches(2.75),Inches(8.5),Inches(1.3),'瓶颈明细',size=64,color=INK,bold=True)
text(s,Inches(0.9),Inches(4.25),Inches(8.5),Inches(0.6),'与生产模板库建设',size=24,color=PRIME2,bold=True)
# 分隔
connector(s,Inches(0.95),Inches(5.2),Inches(5.5),Inches(5.2),LINE,1.2)
# 元信息
text(s,Inches(0.9),Inches(5.4),Inches(6),Inches(0.4),'汇报人',size=10,color=MUTED2)
text(s,Inches(0.9),Inches(5.7),Inches(6),Inches(0.4),'__________',size=14,color=INK,bold=True)
text(s,Inches(3.4),Inches(5.4),Inches(6),Inches(0.4),'部门',size=10,color=MUTED2)
text(s,Inches(3.4),Inches(5.7),Inches(6),Inches(0.4),'PMC 供应链系统组',size=14,color=INK,bold=True)
text(s,Inches(0.9),Inches(6.3),Inches(6),Inches(0.4),'日期',size=10,color=MUTED2)
text(s,Inches(0.9),Inches(6.6),Inches(6),Inches(0.4),'2026.09',size=14,color=INK,bold=True)

# ============ 2. 目录 ============
s=prs.slides.add_slide(BLANK)
base(s)
rect(s,0,0,SW,Inches(0.22),PRIMARY)
rect(s,0,Inches(0.22),Inches(3.2),Inches(0.05),ACCENT)
text(s,Inches(0.6),Inches(0.6),Inches(8),Inches(0.6),'目  录',size=30,color=INK,bold=True)
text(s,Inches(0.6),Inches(1.15),Inches(8),Inches(0.35),'CONTENTS',size=11,color=MUTED2)
connector(s,Inches(0.6),Inches(1.65),Inches(12.73),Inches(1.65),LINE,0.75)
items=[('01','项目背景与角色','为什么做这件事 · 我负责什么'),
('02','瓶颈明细：做了什么','前端 · 后端 · 数据库 一条线打通'),
('03','瓶颈明细：怎么做的','导入 / 导出 / 拆月 / 风险 四个关键点'),
('04','D:\\新 模板库盘点','13 个模板 + 3D 看板 + 库存模板集'),
('05','阶段收获与后续','成长 · 踩坑 · 下一步')]
y=Inches(2.05)
for i,(no,t,d) in enumerate(items):
    # 编号圆
    oval(s,Inches(0.6),y,Inches(0.62),Inches(0.62),PRIMARY)
    text(s,Inches(0.6),y,Inches(0.62),Inches(0.62),no,size=15,color=WHITE,bold=True,align=PP_ALIGN.CENTER,anchor=MSO_ANCHOR.MIDDLE)
    text(s,Inches(1.5),y-Inches(0.05),Inches(8),Inches(0.4),t,size=18,color=INK,bold=True)
    text(s,Inches(1.5),y+Inches(0.36),Inches(9.5),Inches(0.35),d,size=12,color=MUTED)
    # 右侧序号大字
    text(s,Inches(11.6),y-Inches(0.05),Inches(1.2),Inches(0.7),no,size=30,color=SOFT,bold=True,align=PP_ALIGN.RIGHT)
    if i<len(items)-1:
        connector(s,Inches(0.6),y+Inches(0.78),Inches(12.73),y+Inches(0.78),LINE,0.5)
    y+=Inches(0.95)
footer(s)

# ============ 3. 扉页 01 ============
section_divider('01','项目背景与角色','Background & Role')

# ============ 4. 项目背景 ============
s=prs.slides.add_slide(BLANK)
base(s)
content_header(s,'01','项目背景与角色','业务痛点 · 我的角色与范围')
# 左：痛点
card(s,Inches(0.6),Inches(1.85),Inches(6.05),Inches(4.95),accent=ACCENT)
text(s,Inches(0.9),Inches(2.05),Inches(5.5),Inches(0.4),'业务痛点',size=17,color=ACCENT,bold=True)
text(s,Inches(0.9),Inches(2.5),Inches(5.5),Inches(0.3),'Why we build it',size=10,color=MUTED2)
bullets(s,Inches(0.9),Inches(3.0),Inches(5.5),Inches(3.7),[
 '每月手工拼「瓶颈明细」Excel，源数据 8 类、机种几十个，纯手工易错、耗 1~3 小时。',
 '没有数据沉淀：每次重传重算，备注、替代组、到料计划无法回写，协作靠拷文件。',
 '看板与查询页字段各写一套，规则对不上，分析汇总和看板数据经常不一致。'],size=13,color=INK,gap=12,marker='—',mcolor=ACCENT)
# 右：我的角色
card(s,Inches(6.85),Inches(1.85),Inches(5.88),Inches(4.95),accent=PRIMARY)
text(s,Inches(7.15),Inches(2.05),Inches(5.5),Inches(0.4),'我的角色与范围',size=17,color=PRIMARY,bold=True)
text(s,Inches(7.15),Inches(2.5),Inches(5.5),Inches(0.3),'What I own',size=10,color=MUTED2)
bullets(s,Inches(7.15),Inches(3.0),Inches(5.4),Inches(3.7),[
 '负责「项目价值分析 - 瓶颈明细」端到端：前端页面 + 后端服务 + 数据库。',
 '维护 D:\\新 下业务模板库：13 个 xlsm 模板 + 3D 看板 + 库存模板集。',
 '遵守仓库规约：看板与查询页共用字段配置，业务规则只在后端算一次。'],size=13,color=INK,gap=12,marker='—',mcolor=PRIMARY)
footer(s)
