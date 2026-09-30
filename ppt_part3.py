# -*- coding: utf-8 -*-
from ppt_part2 import *

# 6. 一键导出
s=prs.slides.add_slide(BLANK)
header(s,'03  核心功能：一键导出','Export','06')
text(s,Inches(0.6),Inches(1.3),Inches(12),Inches(0.5),'输出：需求汇总 + 瓶颈汇总（风险料号）+ 各机种 Sheet，Sheet 名与模板一致',size=14,color=GRAY)
blocks=[('生成 Sheet',LBLUE,BLUE,['BnSummaryExporter 需求汇总','BnSummaryExporter 瓶颈汇总(风险)','BnModelOutputSheetNames 按投产计划生成机种页签','Sheet 名与投产计划 C 列一一对应']),
('公式与样式',LPURPLE,PURPLE,['BnFormulaBuilder / BnFormulaRegistry','BnInventoryExportFormulas 库存公式','BnRiskFormulaLogic 风险公式','BnModelBlockBorderPainter 边框','BnExportStyles / BnOutSheetTheme 主题','BnOfficeOpenXmlPackaging 直接改 OOXML']),
('性能与下载',YELLOW,AMBER,['SXSSFWorkbook 流式写 200 行窗口','BnExportPrefetch 预取数据','BnZipXlsxFinisher 流式打包','前端 blob 下载 + 耗时埋点','服务端返回 x-bn-export-ms 各阶段耗时'])]
x=Inches(0.5); cw=Inches(4.1); ch=Inches(4.6); cy=Inches(2.0)
for title,fill,fg,items in blocks:
    rect(s,x,cy,cw,ch,fill); rect(s,x,cy,cw,Inches(0.5),fg)
    text(s,x,cy+Inches(0.06),cw,Inches(0.4),title,size=15,color=WHITE,bold=True,align=PP_ALIGN.CENTER)
    bullets(s,x+Inches(0.15),cy+Inches(0.6),cw-Inches(0.3),ch-Inches(0.7),items,size=11,color=NAVY,gap=2)
    x+=cw+Inches(0.25)
text(s,Inches(0.5),Inches(6.85),Inches(12),Inches(0.4),'前端导出后展示服务端各阶段耗时，便于定位性能瓶颈',size=12,color=GRAY,align=PP_ALIGN.CENTER)

# 7. 拆月 + 风险
s=prs.slides.add_slide(BLANK)
header(s,'03  核心功能：拆月成周 + 风险评估','Split Month & Risk','07')
text(s,Inches(0.6),Inches(1.3),Inches(6),Inches(0.5),'拆月成周',size=18,color=BLUE,bold=True)
bullets(s,Inches(0.7),Inches(1.85),Inches(6),Inches(3.5),[
 'BN_SplitMonthForUser 存储过程：月列→第 4 周，前 3 周空列插入。',
 'BN_WeekLabelsForMonth 函数：按月号自动生成 7/1`7/7 形式周标签。',
 'BnMonthWeekSplitter：Java 端生成 4 个周标签传参，校验反引号分隔符。',
 'BnSplitMonthAsyncJob + 前端轮询：大库拆月异步执行，3s 轮询 job-status。',
 '投产/需求汇总无月列时自动跳过，只拆 RD/到料。'],size=12)
text(s,Inches(7.0),Inches(1.3),Inches(6),Inches(0.5),'风险料号评估',size=18,color=RED,bold=True)
bullets(s,Inches(7.1),Inches(1.85),Inches(6),Inches(3.5),[
 'BnRiskEvaluator + BnRiskFormulaLogic：按缺口/到料/库存算风险等级。',
 'BnRiskPeriodFlags：标记各周期是否风险，驱动颜色高亮。',
 'BnModelRiskFormatter：瓶颈汇总 Sheet 风险料号红色标识。',
 'BnSummaryRiskSupport：需求/瓶颈汇总共用风险计算逻辑。',
 '风险结果直接落到导出 Excel 公式，前端不重算。'],size=12)

# 8. 技术亮点
s=prs.slides.add_slide(BLANK)
header(s,'04  技术亮点','Highlights','08')
cards=[('公式注入',LBLUE,BLUE,['BnWorksheetFormulaInjector 直接往 sheet XML 注公式','BnOoxmlFormulaSanitizer 清洗非法引用','BnLetFormulaTransform 处理 LET 等新函数','数千条公式不靠 POI 逐格写']),
('备注回写',LPURPLE,PURPLE,['BnSheetExtraStore 按 Sheet+料号+块内行号回写','不绑 Excel 绝对行，表头漂移也能找回','旧版兼容 legacyFullKey / legacyRowKey','折叠分组 OutlineGroup 持久化']),
('用户隔离',YELLOW,AMBER,['所有业务表带 UploadUser + 索引','admin viewAll 可看全部','BnUploadUserCleaner 重传先清旧','BN_ImportActive 控制拆月批次']),
('性能优化',LGREEN,GREEN,['SXSSF 200 行流式写','BnExportPrefetch 一次性取数','BnZipBytes 流式打包降内存','各阶段耗时埋点 x-bn-export-*'])]
x=Inches(0.5); y=Inches(1.4); cw=Inches(6.1); ch=Inches(2.7)
for i,(title,fill,fg,items) in enumerate(cards):
    cx=x+(i%2)*(cw+Inches(0.25)); cy=y+(i//2)*(ch+Inches(0.2))
    rect(s,cx,cy,cw,ch,fill); rect(s,cx,cy,Inches(0.12),ch,fg)
    text(s,cx+Inches(0.25),cy+Inches(0.1),cw,Inches(0.4),title,size=15,color=fg,bold=True)
    bullets(s,cx+Inches(0.25),cy+Inches(0.55),cw-Inches(0.4),ch-Inches(0.6),items,size=11,color=NAVY,gap=2)
