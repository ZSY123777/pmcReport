# -*- coding: utf-8 -*-
from pptx import Presentation
from pptx.util import Inches, Pt
from pptx.dml.color import RGBColor
from pptx.enum.text import PP_ALIGN
from pptx.enum.shapes import MSO_SHAPE

NAVY=RGBColor(0x0F,0x17,0x2A); BLUE=RGBColor(0x25,0x63,0xEB)
LBLUE=RGBColor(0xEF,0xF6,0xFF); GREEN=RGBColor(0x05,0x96,0x69)
AMBER=RGBColor(0xB4,0x53,0x09); GRAY=RGBColor(0x47,0x55,0x69)
LGRAY=RGBColor(0xF1,0xF5,0xF9); WHITE=RGBColor(0xFF,0xFF,0xFF)
PURPLE=RGBColor(0x7C,0x3A,0xED); LPURPLE=RGBColor(0xF5,0xF3,0xFF)
RED=RGBColor(0xDC,0x26,0x26)

prs=Presentation()
prs.slide_width=Inches(13.333); prs.slide_height=Inches(7.5)
SW,SH=prs.slide_width,prs.slide_height
BLANK=prs.slide_layouts[6]

def rect(s,x,y,w,h,fill,line=None):
    sh=s.shapes.add_shape(MSO_SHAPE.RECTANGLE,x,y,w,h)
    sh.fill.solid(); sh.fill.fore_color.rgb=fill
    if line is None: sh.line.fill.background()
    else: sh.line.color.rgb=line; sh.line.width=Pt(0.75)
    sh.shadow.inherit=False
    return sh

def text(s,x,y,w,h,t,size=14,color=NAVY,bold=False,align=PP_ALIGN.LEFT,font='å¾®è½¯é›…é»‘'):
    tb=s.shapes.add_textbox(x,y,w,h); tf=tb.text_frame; tf.word_wrap=True
    tf.margin_left=tf.margin_right=Pt(2); tf.margin_top=tf.margin_bottom=Pt(2)
    for i,ln in enumerate(t.split('\n')):
        p=tf.paragraphs[0] if i==0 else tf.add_paragraph()
        p.alignment=align
        r=p.add_run(); r.text=ln
        r.font.size=Pt(size); r.font.bold=bold; r.font.color.rgb=color; r.font.name=font
    return tb

def bullets(s,x,y,w,h,items,size=14,color=NAVY,gap=4):
    tb=s.shapes.add_textbox(x,y,w,h); tf=tb.text_frame; tf.word_wrap=True
    for i,it in enumerate(items):
        p=tf.paragraphs[0] if i==0 else tf.add_paragraph()
        p.space_after=Pt(gap)
        r=p.add_run(); r.text='â€¢ '+it
        r.font.size=Pt(size); r.font.color.rgb=color; r.font.name='å¾®è½¯é›…é»‘'
    return tb

def header(s,title,sub=None,idx=None):
    rect(s,0,0,SW,Inches(1.0),NAVY)
    rect(s,0,Inches(1.0),SW,Inches(0.06),BLUE)
    text(s,Inches(0.5),Inches(0.18),Inches(11),Inches(0.6),title,size=26,color=WHITE,bold=True)
    if sub: text(s,Inches(0.5),Inches(0.62),Inches(11),Inches(0.35),sub,size=12,color=RGBColor(0xC7,0xD2,0xFE))
    if idx: text(s,Inches(12.2),Inches(0.32),Inches(1.0),Inches(0.4),idx,size=12,color=WHITE,align=PP_ALIGN.RIGHT)

def chip(s,x,y,t,fill=LBLUE,fg=BLUE):
    rect(s,x,y,Inches(1.6),Inches(0.34),fill)
    text(s,x,y+Inches(0.04),Inches(1.6),Inches(0.3),t,size=11,color=fg,align=PP_ALIGN.CENTER,bold=True)

print("helpers ready")

# ============ 1. ·âÃæ ============
s=prs.slides.add_slide(BLANK)
rect(s,0,0,SW,SH,NAVY)
rect(s,0,Inches(5.2),SW,Inches(0.08),BLUE)
rect(s,Inches(0.8),Inches(2.3),Inches(0.18),Inches(2.6),BLUE)
text(s,Inches(1.2),Inches(2.2),Inches(11),Inches(1.2),'ĞÂÈË½×¶Î»ã±¨',size=54,color=WHITE,bold=True)
text(s,Inches(1.2),Inches(3.5),Inches(11),Inches(0.6),'ÏîÄ¿¼ÛÖµ·ÖÎö ¡¤ Æ¿¾±Ã÷Ï¸  +  Éú²úÄ£°å¿â½¨Éè',size=22,color=RGBColor(0xC7,0xD2,0xFE))
text(s,Inches(1.2),Inches(5.5),Inches(11),Inches(0.5),'»ã±¨ÈË£ºÕ²  ¡¤  2026.09',size=14,color=RGBColor(0x94,0xA3,0xB8))
text(s,Inches(1.2),Inches(6.0),Inches(11),Inches(0.5),'²¿ÃÅ£ºPMC ¹©Ó¦Á´ÏµÍ³×é',size=14,color=RGBColor(0x94,0xA3,0xB8))

# ============ 2. Ä¿Â¼ ============
s=prs.slides.add_slide(BLANK)
header(s,'»ã±¨Ä¿Â¼','Contents')
items=[('01','ÏîÄ¿±³¾°Óë½ÇÉ«','ÎªÊ²Ã´×ö¡¢ÎÒ¸ºÔğÊ²Ã´'),('02','Æ¿¾±Ã÷Ï¸£ºÕûÌå·½°¸','Ç°¶Ë + ºó¶Ë + Êı¾İ¿â'),
('03','Æ¿¾±Ã÷Ï¸£ººËĞÄ¹¦ÄÜ','µ¼Èë / µ¼³ö / ²ğÔÂ / ·çÏÕ'),('04','Æ¿¾±Ã÷Ï¸£º¼¼ÊõÁÁµã','¹«Ê½ / ±¸×¢ / ¸ôÀë / ĞÔÄÜ'),
('05','D:\ĞÂ Ä£°å¿âÅÌµã','13 Ä£°å + ¿´°å + ¿â´æ¼¯'),('06','½×¶ÎÊÕ»ñÓëºóĞø¼Æ»®','³É³¤¡¢²È¿Ó¡¢ÏÂÒ»²½')]
y=Inches(1.6)
for no,t,d in items:
    rect(s,Inches(0.8),y,Inches(0.7),Inches(0.7),BLUE)
    text(s,Inches(0.8),y+Inches(0.12),Inches(0.7),Inches(0.5),no,size=20,color=WHITE,bold=True,align=PP_ALIGN.CENTER)
    text(s,Inches(1.7),y+Inches(0.02),Inches(6),Inches(0.4),t,size=18,color=NAVY,bold=True)
    text(s,Inches(1.7),y+Inches(0.4),Inches(8),Inches(0.3),d,size=12,color=GRAY)
    y+=Inches(0.86)

# ============ 3. ÏîÄ¿±³¾° ============
s=prs.slides.add_slide(BLANK)
header(s,'01  ÏîÄ¿±³¾°Óë½ÇÉ«','Background & Role','03')
text(s,Inches(0.6),Inches(1.3),Inches(12),Inches(0.5),'ÒµÎñÍ´µã',size=18,color=BLUE,bold=True)
bullets(s,Inches(0.7),Inches(1.8),Inches(12),Inches(1.6),[
 'PMC Ã¿ÔÂÊÖ¹¤Æ´¡¸Æ¿¾±Ã÷Ï¸¡¹Excel£ºÔ´Êı¾İ 8 Àà¡¢»úÖÖÊıÊ®¸ö¡¢ÖÜÆÚÁĞ¼¸Ê®ÁĞ£¬´¿ÊÖ¹¤Ò×´íÇÒºÄÊ± 1~3 Ğ¡Ê±¡£',
 'Ô­ÓĞÁ÷³ÌÃ»ÓĞÊı¾İ³Áµí£ºÃ¿´ÎÖØ´«ÖØËã£¬±¸×¢¡¢Ìæ´ú×é¡¢µ½ÁÏ¼Æ»®ÎŞ·¨»ØĞ´£¬¿çÈËĞ­×÷¿¿¿½ÎÄ¼ş¡£',
 '¿´°åÓë²éÑ¯Ò³×Ö¶Î¸÷Ğ´Ò»Ì×£¬ÏûºÄ¹æÔò¡¢°æ±¾È¡Öµ¾­³£¶Ô²»ÉÏ£¬·ÖÎö»ã×ÜÓë¿´°åÊı¾İ²»Ò»ÖÂ¡£'],size=14)
text(s,Inches(0.6),Inches(3.7),Inches(12),Inches(0.5),'ÎÒµÄ½ÇÉ«Óë·¶Î§',size=18,color=BLUE,bold=True)
bullets(s,Inches(0.7),Inches(4.2),Inches(12),Inches(2.6),[
 '¸ºÔğ¡¸ÏîÄ¿¼ÛÖµ·ÖÎö - Æ¿¾±Ã÷Ï¸¡¹¶Ëµ½¶Ë¿ª·¢£ºÇ°¶Ë Vue Ò³Ãæ + ºó¶Ë Java ·şÎñ + SQL Server ±í½á¹¹Óë´æ´¢¹ı³Ì¡£',
 'Î¬»¤ D:\ĞÂ ÏÂÒµÎñÄ£°å¿â£º13 ¸ö xlsm Ä£°å + 3D ¿´°å£¨pvaDashboard£©+ RD ÎïÁÏ¿â´æÊı¾İÄ£°å¼¯¡£',
 '×ñÑ­²Ö¿â¹æÔ¼£º¿´°åÓë²éÑ¯Ò³¹²ÓÃ analysisFields.js / versions.js£¬ÒµÎñ¹æÔòÖ»ÔÚºó¶ËËãÒ»´Î¡£'],size=14)
print("slides 1-3 done")

# ============ 4. ÕûÌå·½°¸ ============
s=prs.slides.add_slide(BLANK)
header(s,'02  Æ¿¾±Ã÷Ï¸£ºÕûÌå·½°¸','Architecture','04')
col_w=Inches(4.1); col_h=Inches(4.6); col_y=Inches(1.5)
cols=[('Ç°¶Ë budget/...',LBLUE,BLUE,['pvaBottleneckDetail/','Home.vue ²Ù×÷Á÷³Ì + Í¶²ú¼Æ»®Ô¤ÀÀ','ÉÏ´« Excel ¡ú Ìæ»»ÎÒµÄÊı¾İ','Ò»¼ü¡¸Éú³ÉÆ¿¾±²¢µ¼³ö¡¹','Ë¢ĞÂÍ¶²ú¼Æ»® / ²ğÔÂÂÖÑ¯','Element Plus + axios 10min ³¬Ê±']),
('ºó¶Ë pva-service',LGRAY,GRAY,['com.pva.bottleneck/ (90+ Àà)','Importer ½âÎö 8 ÀàÔ´ Sheet','Exporter SXSSF Á÷Ê½Ğ´¶à Sheet','BnSplitMonthService ²ğÔÂ³ÉÖÜ','BnRiskEvaluator ·çÏÕÁÏºÅ','BnSheetExtraStore ±¸×¢»ØĞ´']),
('Êı¾İ¿â SQL Server',RGBColor(0xFE,0xF3,0xC7),AMBER,['BN_AltGroup ´óÌæ´ú×é','BN_ProdPlan Í¶²ú¼Æ»®','BN_BomList BOM Çåµ¥','BN_MaterialMaster ÎïÁÏÖ÷Êı¾İ','BN_RdDemand RD ĞèÇó','BN_Inventory / Block ¿â´æ','BN_ArrivalPlan µ½ÁÏ','BN_LocationOwner ¿âÎ»','BN_SheetExtra ±¸×¢'])]
x=Inches(0.5)
for title,fill,fg,items in cols:
    rect(s,x,col_y,col_w,col_h,fill)
    rect(s,x,col_y,col_w,Inches(0.5),fg)
    text(s,x,col_y+Inches(0.06),col_w,Inches(0.4),title,size=15,color=WHITE,bold=True,align=PP_ALIGN.CENTER)
    bullets(s,x+Inches(0.15),col_y+Inches(0.6),col_w-Inches(0.3),col_h-Inches(0.7),items,size=11,color=NAVY,gap=2)
    x+=col_w+Inches(0.25)
text(s,Inches(0.5),Inches(6.35),Inches(12),Inches(0.4),'Êı¾İÁ÷£ºExcel ÉÏ´« ¡ú ½âÎöÈë 8 ÕÅÒµÎñ±í ¡ú Ò»¼üµ¼³ö»ØĞ´¹«Ê½/±¸×¢/ÕÛµş ¡ú ¶à Sheet Êä³ö',size=12,color=GRAY,align=PP_ALIGN.CENTER)

# ============ 5. µ¼Èë½âÎö ============
s=prs.slides.add_slide(BLANK)
header(s,'03  ºËĞÄ¹¦ÄÜ£ºµ¼Èë½âÎö','Import','05')
text(s,Inches(0.6),Inches(1.3),Inches(12),Inches(0.5),'8 ÀàÔ´ Sheet Ò»´ÎÈë¿â£¬°´ UploadUser ¸ôÀë + ÅúÁ¿Ìæ»»',size=14,color=GRAY)
tags=['´óÌæ´ú×é','Í¶²ú¼Æ»®','BOMÇåµ¥','ÎïÁÏÖ÷Êı¾İ','¿â´æÊı¾İ','¿â´æ½ûÓÃ','µ½ÁÏ¼Æ»®','¿âÎ»¹éÊô']
x=Inches(0.6); y=Inches(1.9)
for t in tags:
    chip(s,x,y,t); x+=Inches(1.7)
    if x>Inches(11.5): x=Inches(0.6); y+=Inches(0.5)
text(s,Inches(0.6),Inches(2.7),Inches(12),Inches(0.5),'¹Ø¼üÊµÏÖµã',size=16,color=BLUE,bold=True)
bullets(s,Inches(0.7),Inches(3.2),Inches(12),Inches(3.8),[
 'BottleneckDetailImporter£º°´ Sheet Ãû·Ö·¢½âÎö£¬ÁĞ¶¨Î»ÓÃ BnSourceCols / BnModelSheetColumns£¬¼æÈİ±íÍ·Æ¯ÒÆÓëºÏ²¢µ¥Ôª¸ñ¡£',
 'BnImportBatch£ºÅúÁ¿µ¼ÈëÖ§³Ö ImportBatchId£¬ÅäºÏ BN_ImportActive ÊµÏÖ¡¸²ğ»ù×¼±íºó×Ô¶¯Éú³É²ğÖÜ¡¹¡£',
 'BnUserDataScope£ºËùÓĞ²éÑ¯°´ UploadUser ¹ıÂË£¬admin ¿É¿´È«²¿£»BnUploadUserCleaner ÏÈÇå¾ÉÔÙĞ´ĞÂ¡£',
 'BnBulkInserter£ºJdbcTemplate ÅúÁ¿²åÈë£¬´óÎÄ¼ş£¨ÊıÊ® MB£©1~3 ·ÖÖÓÄÚÍê³É½âÎöÈë¿â¡£',
 'Èİ´í£º±¨·ÏÂÊÁĞ·Å¿íµ½ NVARCHAR(500)£¬Ê±¼äÁĞÍ³Ò»´æÎÄ±¾£¬±ÜÃâ Excel ¸ñÊ½²»Ò»ÖÂ¶ªÊı¾İ¡£'],size=13)
print("slides 4-5 done")

# ============ 6. Ò»¼üµ¼³ö ============
s=prs.slides.add_slide(BLANK)
header(s,'03  ºËĞÄ¹¦ÄÜ£ºÒ»¼üµ¼³ö','Export','06')
text(s,Inches(0.6),Inches(1.3),Inches(12),Inches(0.5),'Êä³ö£ºĞèÇó»ã×Ü + Æ¿¾±»ã×Ü£¨·çÏÕÁÏºÅ£©+ ¸÷»úÖÖ Sheet£¬Sheet ÃûÓëÄ£°åÒ»ÖÂ',size=14,color=GRAY)
blocks=[('Éú³É Sheet',LBLUE,BLUE,['BnSummaryExporter ĞèÇó»ã×Ü','BnSummaryExporter Æ¿¾±»ã×Ü(·çÏÕ)','BnModelOutputSheetNames °´Í¶²ú¼Æ»®Éú³É»úÖÖÒ³Ç©','Sheet ÃûÓëÍ¶²ú¼Æ»® C ÁĞÒ»Ò»¶ÔÓ¦']),
('¹«Ê½ÓëÑùÊ½',LPURPLE,PURPLE,['BnFormulaBuilder / BnFormulaRegistry','BnInventoryExportFormulas ¿â´æ¹«Ê½','BnRiskFormulaLogic ·çÏÕ¹«Ê½','BnModelBlockBorderPainter ±ß¿ò','BnExportStyles / BnOutSheetTheme Ö÷Ìâ','BnOfficeOpenXmlPackaging Ö±½Ó¸Ä OOXML']),
('ĞÔÄÜÓëÏÂÔØ',RGBColor(0xFE,0xF3,0xC7),AMBER,['SXSSFWorkbook Á÷Ê½Ğ´ 200 ĞĞ´°¿Ú','BnExportPrefetch Ô¤È¡Êı¾İ','BnZipXlsxFinisher Á÷Ê½´ò°ü','Ç°¶Ë blob ÏÂÔØ + ºÄÊ±Âñµã','·şÎñ¶Ë·µ»Ø x-bn-export-ms ¸÷½×¶ÎºÄÊ±'])]
x=Inches(0.5); cw=Inches(4.1); ch=Inches(4.6); cy=Inches(2.0)
for title,fill,fg,items in blocks:
    rect(s,x,cy,cw,ch,fill); rect(s,x,cy,cw,Inches(0.5),fg)
    text(s,x,cy+Inches(0.06),cw,Inches(0.4),title,size=15,color=WHITE,bold=True,align=PP_ALIGN.CENTER)
    bullets(s,x+Inches(0.15),cy+Inches(0.6),cw-Inches(0.3),ch-Inches(0.7),items,size=11,color=NAVY,gap=2)
    x+=cw+Inches(0.25)
text(s,Inches(0.5),Inches(6.85),Inches(12),Inches(0.4),'Ç°¶Ëµ¼³öºóÕ¹Ê¾·şÎñ¶Ë¸÷½×¶ÎºÄÊ±£¬±ãÓÚ¶¨Î»ĞÔÄÜÆ¿¾±',size=12,color=GRAY,align=PP_ALIGN.CENTER)

# ============ 7. ²ğÔÂ³ÉÖÜ + ·çÏÕÆÀ¹À ============
s=prs.slides.add_slide(BLANK)
header(s,'03  ºËĞÄ¹¦ÄÜ£º²ğÔÂ³ÉÖÜ + ·çÏÕÆÀ¹À','Split Month & Risk','07')
text(s,Inches(0.6),Inches(1.3),Inches(6),Inches(0.5),'²ğÔÂ³ÉÖÜ',size=18,color=BLUE,bold=True)
bullets(s,Inches(0.7),Inches(1.85),Inches(6),Inches(3.5),[
 'BN_SplitMonthForUser ´æ´¢¹ı³Ì£ºÔÂÁĞ¡úµÚ 4 ÖÜ£¬Ç° 3 ÖÜ¿ÕÁĞ²åÈë¡£',
 'BN_WeekLabelsForMonth º¯Êı£º°´ÔÂºÅ×Ô¶¯Éú³É 7/1`7/7 ĞÎÊ½ÖÜ±êÇ©¡£',
 'BnMonthWeekSplitter£ºJava ¶ËÉú³É 4 ¸öÖÜ±êÇ©´«²Î£¬Ğ£Ñé·´ÒıºÅ·Ö¸ô·û¡£',
 'BnSplitMonthAsyncJob + Ç°¶ËÂÖÑ¯£º´ó¿â²ğÔÂÒì²½Ö´ĞĞ£¬3s ÂÖÑ¯ job-status¡£',
 'Í¶²ú/ĞèÇó»ã×ÜÎŞÔÂÁĞÊ±×Ô¶¯Ìø¹ı£¬Ö»²ğ RD/µ½ÁÏ¡£'],size=12)
text(s,Inches(7.0),Inches(1.3),Inches(6),Inches(0.5),'·çÏÕÁÏºÅÆÀ¹À',size=18,color=RED,bold=True)
bullets(s,Inches(7.1),Inches(1.85),Inches(6),Inches(3.5),[
 'BnRiskEvaluator + BnRiskFormulaLogic£º°´È±¿Ú/µ½ÁÏ/¿â´æËã·çÏÕµÈ¼¶¡£',
 'BnRiskPeriodFlags£º±ê¼Ç¸÷ÖÜÆÚÊÇ·ñ·çÏÕ£¬Çı¶¯ÑÕÉ«¸ßÁÁ¡£',
 'BnModelRiskFormatter£ºÆ¿¾±»ã×Ü Sheet ·çÏÕÁÏºÅºìÉ«±êÊ¶¡£',
 'BnSummaryRiskSupport£ºĞèÇó/Æ¿¾±»ã×Ü¹²ÓÃ·çÏÕ¼ÆËãÂß¼­¡£',
 '·çÏÕ½á¹ûÖ±½ÓÂäµ½µ¼³ö Excel ¹«Ê½£¬Ç°¶Ë²»ÖØËã¡£'],size=12)
print("slides 6-7 done")

# ============ 8. ¼¼ÊõÁÁµã ============
s=prs.slides.add_slide(BLANK)
header(s,'04  ¼¼ÊõÁÁµã','Highlights','08')
cards=[('¹«Ê½×¢Èë',LBLUE,BLUE,['BnWorksheetFormulaInjector Ö±½ÓÍù sheet XML ×¢¹«Ê½','BnOoxmlFormulaSanitizer ÇåÏ´·Ç·¨ÒıÓÃ','BnLetFormulaTransform ´¦Àí LET µÈĞÂº¯Êı','ÊıÇ§Ìõ¹«Ê½²»¿¿ POI Öğ¸ñĞ´']),
('±¸×¢»ØĞ´',LPURPLE,PURPLE,['BnSheetExtraStore °´ Sheet+ÁÏºÅ+¿éÄÚĞĞºÅ»ØĞ´','²»°ó Excel ¾ø¶ÔĞĞ£¬±íÍ·Æ¯ÒÆÒ²ÄÜÕÒ»Ø','¾É°æ¼æÈİ legacyFullKey / legacyRowKey','ÕÛµş·Ö×é OutlineGroup ³Ö¾Ã»¯']),
('ÓÃ»§¸ôÀë',RGBColor(0xFE,0xF3,0xC7),AMBER,['ËùÓĞÒµÎñ±í´ø UploadUser + Ë÷Òı','admin viewAll ¿É¿´È«²¿','BnUploadUserCleaner ÖØ´«ÏÈÇå¾É','BN_ImportActive ¿ØÖÆ²ğÔÂÅú´Î']),
('ĞÔÄÜÓÅ»¯',RGBColor(0xDC,0xFC,0xE7),GREEN,['SXSSF 200 ĞĞÁ÷Ê½Ğ´','BnExportPrefetch Ò»´ÎĞÔÈ¡Êı','BnZipBytes Á÷Ê½´ò°ü½µÄÚ´æ','¸÷½×¶ÎºÄÊ±Âñµã x-bn-export-*'])]
x=Inches(0.5); y=Inches(1.4); cw=Inches(6.1); ch=Inches(2.7)
for i,(title,fill,fg,items) in enumerate(cards):
    cx=x+(i%2)*(cw+Inches(0.25)); cy=y+(i//2)*(ch+Inches(0.2))
    rect(s,cx,cy,cw,ch,fill); rect(s,cx,cy,Inches(0.12),ch,fg)
    text(s,cx+Inches(0.25),cy+Inches(0.1),cw,Inches(0.4),title,size=15,color=fg,bold=True)
    bullets(s,cx+Inches(0.25),cy+Inches(0.55),cw-Inches(0.4),ch-Inches(0.6),items,size=11,color=NAVY,gap=2)

# ============ 9. D:\ĞÂ Ä£°å¿â ============
s=prs.slides.add_slide(BLANK)
header(s,'05  D:\ĞÂ Ä£°å¿â¹¦ÄÜÅÌµã','Template Library','09')
text(s,Inches(0.6),Inches(1.3),Inches(12),Inches(0.5),'13 ¸ö xlsm ÒµÎñÄ£°å + 3D ¿´°å + RD ¿â´æÄ£°å¼¯',size=14,color=GRAY)
# ×óÁĞ£ºÄ£°å
rect(s,Inches(0.5),Inches(1.9),Inches(7.6),Inches(5.2),LGRAY)
rect(s,Inches(0.5),Inches(1.9),Inches(7.6),Inches(0.45),NAVY)
text(s,Inches(0.7),Inches(1.95),Inches(7),Inches(0.4),'ÒµÎñÄ£°å£¨xlsm£©',size=14,color=WHITE,bold=True)
tpl=['Æ¿¾±±í_Ò»¼üµ¼Èë ¡ª Æ¿¾±Ã÷Ï¸Ö÷Èë¿Ú','Ïà¸ÉÆ¿¾±»ã×ÜÄ£°å ¡ª Æ¿¾±»ã×ÜÊä³ö','SMTÆ¿¾±¶©µ¥¿´°å_RD+Á¿²úµ½ÁÏÄ£°å ¡ª Ò»¼üÖ´ĞĞ',
'RD SMT×ÜĞèÇóÄ£°æ 9.11 ¡ª RD ĞèÇó»ã×Ü','RD_chip8.28 ¡ª chip ÀàĞèÇó','SmallIC ²ßÂÔ±¸ÁÏ RD26.8.26 ¡ª ±¸ÁÏ²ßÂÔ',
'SMTÏÂµ¥ºËËãÄ£°å26.8.31 ¡ª ÏÂµ¥ºËËã','27Äê²âËã Laser&DSP·ÖÅä°æ±¾ 0903 ¡ª ±È¶ÔºÏ²¢','COC_CB_Tool ¡ª COC ¹¤¾ß',
'¹Ø¼üĞÔÎïÁÏÃ÷Ï¸ ¡ª ¹Ø¼üÎïÁÏ','ÏîÄ¿BOMµ¼³öÊı¾İÄ£°å ¡ª BOM µ¼³ö','Ìî³ä ¡ª ¸¨ÖúÌî³ä','RDÎïÁÏ¿â´æÊı¾İÄ£°å2026_Ò»¼ü°æ ¡ª ¿â´æÒ»¼ü']
bullets(s,Inches(0.7),Inches(2.45),Inches(7.3),Inches(4.6),tpl,size=11,color=NAVY,gap=1)
# ÓÒÁĞ£º¿´°å + ¿â´æ¼¯
rect(s,Inches(8.3),Inches(1.9),Inches(4.6),Inches(2.5),LPURPLE)
rect(s,Inches(8.3),Inches(1.9),Inches(4.6),Inches(0.45),PURPLE)
text(s,Inches(8.5),Inches(1.95),Inches(4),Inches(0.4),'pvaDashboard 3D ¿´°å',size=14,color=WHITE,bold=True)
bullets(s,Inches(8.5),Inches(2.5),Inches(4.2),Inches(1.9),['ReportOrbit3d µØÇò¹ìµÀ²¼¾Ö','DashboardKpiHub KPI ¼¯¾Û','DashboardDockPanel Ä£¿éÏÂ×ê','3 Ì×Ö÷Ìâ£º3D / Light / SciFi'],size=11,color=NAVY,gap=2)
rect(s,Inches(8.3),Inches(4.6),Inches(4.6),Inches(2.5),RGBColor(0xFE,0xF3,0xC7))
rect(s,Inches(8.3),Inches(4.6),Inches(4.6),Inches(0.45),AMBER)
text(s,Inches(8.5),Inches(4.65),Inches(4),Inches(0.4),'RD ÎïÁÏ¿â´æÊı¾İÄ£°å¼¯',size=14,color=WHITE,bold=True)
bullets(s,Inches(8.5),Inches(5.2),Inches(4.2),Inches(1.9),['RD¿â´æÒ»¼ü°æ.bas Ò»¼ü½Å±¾','SAP / MES Êı¾İÔ´','PIC ´ı½»¸¶¡¢ÁÙÊ±ÁÏºÅ´ı½»¸¶','¿âÎ»¹éÊô¡¢_inspect µ÷ÊÔ²úÎï'],size=11,color=NAVY,gap=2)
print("slides 8-9 done")

# ============ 10. ½×¶ÎÊÕ»ñ ============
s=prs.slides.add_slide(BLANK)
header(s,'06  ½×¶ÎÊÕ»ñÓëºóĞø¼Æ»®','Summary & Next','10')
text(s,Inches(0.6),Inches(1.3),Inches(6),Inches(0.5),'½×¶ÎÊÕ»ñ',size=18,color=GREEN,bold=True)
bullets(s,Inches(0.7),Inches(1.85),Inches(6),Inches(3.5),[
 '´òÍ¨¡¸Excel ÉÏ´« ¡ú Èë¿â ¡ú Ò»¼üµ¼³ö¡¹È«Á´Â·£¬PMC ÔÂ¶ÈÆ¿¾±±í´ÓÊÖ¹¤ 1~3 Ğ¡Ê±½µµ½·ÖÖÓ¼¶¡£',
 '¶ÀÁ¢Íê³É 90+ Java ÀàµÄºó¶ËÄ£¿é£¬ÕÆÎÕ POI / SXSSF / OOXML Ö±¸Ä¡¢JdbcTemplate ÅúÁ¿¡¢SQL Server ´æ´¢¹ı³Ì¡£',
 'Ç°¶ËÕÆÎÕ Vue + Element Plus ´óÎÄ¼şÉÏ´«/ÏÂÔØ¡¢ÂÖÑ¯¡¢´íÎó¶µµ×£»Ñ§»á¿´°åÓë²éÑ¯Ò³×Ö¶Î¹²ÓÃ¹æÔ¼¡£',
 '³Áµí 13 ¸öÒµÎñÄ£°å + 3D ¿´°å + ¿â´æÄ£°å¼¯£¬ĞÎ³É¿É¸´ÓÃµÄÉú²ú²à¹¤¾ß¿â¡£'],size=13)
text(s,Inches(7.0),Inches(1.3),Inches(6),Inches(0.5),'²È¹ıµÄ¿Ó',size=18,color=RED,bold=True)
bullets(s,Inches(7.1),Inches(1.85),Inches(6),Inches(3.5),[
 'Excel ±íÍ·Æ¯ÒÆ / ºÏ²¢µ¥Ôª¸ñµ¼ÖÂÁĞ´íÎ» ¡ú ÓÃ BnSourceCols ¼æÈİ¶¨Î»¡£',
 '´óÎÄ¼şµ¼³ö OOM ¡ú ¸Ä SXSSF + Á÷Ê½´ò°ü + ¸÷½×¶ÎºÄÊ±Âñµã¶¨Î»¡£',
 '±¸×¢°ó¾ø¶ÔĞĞÖØ´«ºó´íÎ» ¡ú ¸Ä³É Sheet+ÁÏºÅ+¿éÄÚĞĞºÅ»ØĞ´¡£',
 '¿´°åÓë²éÑ¯Ò³×Ö¶Î²»Ò»ÖÂ ¡ú ³é¹²ÓÃ analysisFields.js / versions.js¡£'],size=13)
text(s,Inches(0.6),Inches(5.4),Inches(12),Inches(0.5),'ºóĞø¼Æ»®',size=18,color=BLUE,bold=True)
bullets(s,Inches(0.7),Inches(5.95),Inches(12),Inches(1.5),[
 '¼ÌĞøÍêÉÆ pvaProdDemandPlan£¨Í¶²úĞèÇó¼Æ»® Beta~Ramp / Á¼ÂÊ / Í¶²úÃ÷Ï¸£©¶Ëµ½¶ËÁ÷³Ì¡£',
 'Æ¿¾±Ã÷Ï¸½ÓÈë¸ü¶à»úÖÖÄ£°å£¬³ÁµíÍ¨ÓÃµ¼Èë½âÎö¿ò¼Ü£¬¼õÉÙĞÂÄ£°åÊÊÅä³É±¾¡£',
 '3D ¿´°å½ÓÈëÊµÊ±Êı¾İË¢ĞÂ£¬ÓÅ»¯ÏÂ×ê½»»¥ÓëÒÆ¶¯¶ËÊÊÅä¡£'],size=13)

# ============ 11. ½áÎ² ============
s=prs.slides.add_slide(BLANK)
rect(s,0,0,SW,SH,NAVY)
rect(s,0,Inches(3.4),SW,Inches(0.08),BLUE)
text(s,Inches(1),Inches(2.6),Inches(11),Inches(1.0),'Ğ»Ğ»ñöÌı',size=54,color=WHITE,bold=True,align=PP_ALIGN.CENTER)
text(s,Inches(1),Inches(3.7),Inches(11),Inches(0.6),'¿ÒÇë¸÷Î»Ç°±²ÅúÆÀÖ¸Õı',size=20,color=RGBColor(0xC7,0xD2,0xFE),align=PP_ALIGN.CENTER)

import os
out=r'D:\ĞÂ\ĞÂÈË½×¶Î»ã±¨.pptx'
prs.save(out)
print('SAVED:',out)
