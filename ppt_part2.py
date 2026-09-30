# -*- coding: utf-8 -*-
from ppt_part1 import *

# 1. 封面
s=prs.slides.add_slide(BLANK)
rect(s,0,0,SW,SH,NAVY)
rect(s,0,Inches(5.2),SW,Inches(0.08),BLUE)
rect(s,Inches(0.8),Inches(2.3),Inches(0.18),Inches(2.6),BLUE)
text(s,Inches(1.2),Inches(2.2),Inches(11),Inches(1.2),'新人阶段汇报',size=54,color=WHITE,bold=True)
text(s,Inches(1.2),Inches(3.5),Inches(11),Inches(0.6),'项目价值分析 · 瓶颈明细  +  生产模板库建设',size=22,color=INDIGO)
text(s,Inches(1.2),Inches(5.5),Inches(11),Inches(0.5),'汇报人：詹  ·  2026.09',size=14,color=SLATE)
text(s,Inches(1.2),Inches(6.0),Inches(11),Inches(0.5),'部门：PMC 供应链系统组',size=14,color=SLATE)

# 2. 目录
s=prs.slides.add_slide(BLANK)
header(s,'汇报目录','Contents')
items=[('01','项目背景与角色','为什么做、我负责什么'),('02','瓶颈明细：整体方案','前端 + 后端 + 数据库'),
('03','瓶颈明细：核心功能','导入 / 导出 / 拆月 / 风险'),('04','瓶颈明细：技术亮点','公式 / 备注 / 隔离 / 性能'),
('05','D:\\新 模板库盘点','13 模板 + 看板 + 库存集'),('06','阶段收获与后续计划','成长、踩坑、下一步')]
y=Inches(1.6)
for no,t,d in items:
    rect(s,Inches(0.8),y,Inches(0.7),Inches(0.7),BLUE)
    text(s,Inches(0.8),y+Inches(0.12),Inches(0.7),Inches(0.5),no,size=20,color=WHITE,bold=True,align=PP_ALIGN.CENTER)
    text(s,Inches(1.7),y+Inches(0.02),Inches(6),Inches(0.4),t,size=18,color=NAVY,bold=True)
    text(s,Inches(1.7),y+Inches(0.4),Inches(8),Inches(0.3),d,size=12,color=GRAY)
    y+=Inches(0.86)

# 3. 项目背景
s=prs.slides.add_slide(BLANK)
header(s,'01  项目背景与角色','Background & Role','03')
text(s,Inches(0.6),Inches(1.3),Inches(12),Inches(0.5),'业务痛点',size=18,color=BLUE,bold=True)
bullets(s,Inches(0.7),Inches(1.8),Inches(12),Inches(1.6),[
 'PMC 每月手工拼「瓶颈明细」Excel：源数据 8 类、机种数十个、周期列几十列，纯手工易错且耗时 1~3 小时。',
 '原有流程没有数据沉淀：每次重传重算，备注、替代组、到料计划无法回写，跨人协作靠拷文件。',
 '看板与查询页字段各写一套，消耗规则、版本取值经常对不上，分析汇总与看板数据不一致。'],size=14)
text(s,Inches(0.6),Inches(3.7),Inches(12),Inches(0.5),'我的角色与范围',size=18,color=BLUE,bold=True)
bullets(s,Inches(0.7),Inches(4.2),Inches(12),Inches(2.6),[
 '负责「项目价值分析 - 瓶颈明细」端到端开发：前端 Vue 页面 + 后端 Java 服务 + SQL Server 表结构与存储过程。',
 '维护 D:\\新 下业务模板库：13 个 xlsm 模板 + 3D 看板（pvaDashboard）+ RD 物料库存数据模板集。',
 '遵循仓库规约：看板与查询页共用 analysisFields.js / versions.js，业务规则只在后端算一次。'],size=14)

# 4. 整体方案
s=prs.slides.add_slide(BLANK)
header(s,'02  瓶颈明细：整体方案','Architecture','04')
col_w=Inches(4.1); col_h=Inches(4.6); col_y=Inches(1.5)
cols=[('前端 budget/...',LBLUE,BLUE,['pvaBottleneckDetail/','Home.vue 操作流程 + 投产计划预览','上传 Excel → 替换我的数据','一键「生成瓶颈并导出」','刷新投产计划 / 拆月轮询','Element Plus + axios 10min 超时']),
('后端 pva-service',LGRAY,GRAY,['com.pva.bottleneck/ (90+ 类)','Importer 解析 8 类源 Sheet','Exporter SXSSF 流式写多 Sheet','BnSplitMonthService 拆月成周','BnRiskEvaluator 风险料号','BnSheetExtraStore 备注回写']),
('数据库 SQL Server',YELLOW,AMBER,['BN_AltGroup 大替代组','BN_ProdPlan 投产计划','BN_BomList BOM 清单','BN_MaterialMaster 物料主数据','BN_RdDemand RD 需求','BN_Inventory / Block 库存','BN_ArrivalPlan 到料','BN_LocationOwner 库位','BN_SheetExtra 备注'])]
x=Inches(0.5)
for title,fill,fg,items in cols:
    rect(s,x,col_y,col_w,col_h,fill)
    rect(s,x,col_y,col_w,Inches(0.5),fg)
    text(s,x,col_y+Inches(0.06),col_w,Inches(0.4),title,size=15,color=WHITE,bold=True,align=PP_ALIGN.CENTER)
    bullets(s,x+Inches(0.15),col_y+Inches(0.6),col_w-Inches(0.3),col_h-Inches(0.7),items,size=11,color=NAVY,gap=2)
    x+=col_w+Inches(0.25)
text(s,Inches(0.5),Inches(6.35),Inches(12),Inches(0.4),'数据流：Excel 上传 → 解析入 8 张业务表 → 一键导出回写公式/备注/折叠 → 多 Sheet 输出',size=12,color=GRAY,align=PP_ALIGN.CENTER)

# 5. 导入解析
s=prs.slides.add_slide(BLANK)
header(s,'03  核心功能：导入解析','Import','05')
text(s,Inches(0.6),Inches(1.3),Inches(12),Inches(0.5),'8 类源 Sheet 一次入库，按 UploadUser 隔离 + 批量替换',size=14,color=GRAY)
tags=['大替代组','投产计划','BOM清单','物料主数据','库存数据','库存禁用','到料计划','库位归属']
x=Inches(0.6); y=Inches(1.9)
for t in tags:
    chip(s,x,y,t); x+=Inches(1.7)
    if x>Inches(11.5): x=Inches(0.6); y+=Inches(0.5)
text(s,Inches(0.6),Inches(2.7),Inches(12),Inches(0.5),'关键实现点',size=16,color=BLUE,bold=True)
bullets(s,Inches(0.7),Inches(3.2),Inches(12),Inches(3.8),[
 'BottleneckDetailImporter：按 Sheet 名分发解析，列定位用 BnSourceCols / BnModelSheetColumns，兼容表头漂移与合并单元格。',
 'BnImportBatch：批量导入支持 ImportBatchId，配合 BN_ImportActive 实现「拆基准表后自动生成拆周」。',
 'BnUserDataScope：所有查询按 UploadUser 过滤，admin 可看全部；BnUploadUserCleaner 先清旧再写新。',
 'BnBulkInserter：JdbcTemplate 批量插入，大文件（数十 MB）1~3 分钟内完成解析入库。',
 '容错：报废率列放宽到 NVARCHAR(500)，时间列统一存文本，避免 Excel 格式不一致丢数据。'],size=13)
