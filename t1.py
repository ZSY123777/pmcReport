# -*- coding: utf-8 -*-
"""模板系统：配色 / 基元 / 页眉页脚 / 扉页"""
from pptx import Presentation
from pptx.util import Inches, Pt, Emu
from pptx.dml.color import RGBColor
from pptx.enum.text import PP_ALIGN, MSO_ANCHOR
from pptx.enum.shapes import MSO_SHAPE, MSO_CONNECTOR
from pptx.oxml.ns import qn

# ===== 配色（深森林绿 + 烧橙 + 暖白）=====
BG     = RGBColor(0xFA,0xF8,0xF3)   # 暖米白
INK    = RGBColor(0x1F,0x2A,0x37)   # 深墨
PRIMARY= RGBColor(0x1B,0x4B,0x3A)   # 深森林绿
PRIME2 = RGBColor(0x2F,0x6B,0x52)   # 中绿
ACCENT = RGBColor(0xC2,0x41,0x0C)   # 烧橙
ACCENT2= RGBColor(0xE7,0x6F,0x51)   # 浅橙
SOFT   = RGBColor(0xF3,0xF4,0xF1)   # 极浅绿灰
CARD   = RGBColor(0xFF,0xFF,0xFF)   # 卡片白
LINE   = RGBColor(0xE2,0xE5,0xE0)   # 浅线
LGRAY  = RGBColor(0xEE,0xF1,0xED)   # 浅绿灰
MUTED  = RGBColor(0x6B,0x72,0x80)   # 中灰
MUTED2 = RGBColor(0x9C,0xA3,0xAF)   # 弱灰
WHITE  = RGBColor(0xFF,0xFF,0xFF)
GOLD   = RGBColor(0xB4,0x53,0x09)

prs=Presentation()
prs.slide_width=Inches(13.333); prs.slide_height=Inches(7.5)
SW,SH=prs.slide_width,prs.slide_height
BLANK=prs.slide_layouts[6]
PAGE=[0]  # 页码计数

def _noshadow(sh):
    sh.shadow.inherit=False

def rect(s,x,y,w,h,fill,line=None,lw=0.75,shape=MSO_SHAPE.RECTANGLE):
    sh=s.shapes.add_shape(shape,x,y,w,h)
    if fill is None: sh.fill.background()
    else: sh.fill.solid(); sh.fill.fore_color.rgb=fill
    if line is None: sh.line.fill.background()
    else: sh.line.color.rgb=line; sh.line.width=Pt(lw)
    _noshadow(sh); return sh

def rrect(s,x,y,w,h,fill,line=None,lw=0.75,r=0.05):
    sh=rect(s,x,y,w,h,fill,line,lw,MSO_SHAPE.ROUNDED_RECTANGLE)
    try: sh.adjustments[0]=r
    except: pass
    return sh

def oval(s,x,y,w,h,fill,line=None,lw=0.75):
    return rect(s,x,y,w,h,fill,line,lw,MSO_SHAPE.OVAL)

def connector(s,x1,y1,x2,y2,color=LINE,lw=1.0):
    c=s.shapes.add_connector(MSO_CONNECTOR.STRAIGHT,x1,y1,x2,y2)
    c.line.color.rgb=color; c.line.width=Pt(lw); return c

def text(s,x,y,w,h,t,size=14,color=INK,bold=False,align=PP_ALIGN.LEFT,
         font='微软雅黑',anchor=None,spacing=None):
    tb=s.shapes.add_textbox(x,y,w,h); tf=tb.text_frame; tf.word_wrap=True
    tf.margin_left=tf.margin_right=Pt(2); tf.margin_top=tf.margin_bottom=Pt(2)
    if anchor: tf.vertical_anchor=anchor
    for i,ln in enumerate(t.split('\n')):
        p=tf.paragraphs[0] if i==0 else tf.add_paragraph()
        p.alignment=align
        if spacing: p.space_after=Pt(spacing)
        r=p.add_run(); r.text=ln
        r.font.size=Pt(size); r.font.bold=bold; r.font.color.rgb=color; r.font.name=font
    return tb

def bullets(s,x,y,w,h,items,size=13,color=INK,gap=7,marker='—',mcolor=None):
    tb=s.shapes.add_textbox(x,y,w,h); tf=tb.text_frame; tf.word_wrap=True
    mc=mcolor or color
    for i,it in enumerate(items):
        p=tf.paragraphs[0] if i==0 else tf.add_paragraph()
        p.space_after=Pt(gap)
        r=p.add_run(); r.text=marker+'  '
        r.font.size=Pt(size); r.font.color.rgb=mc; r.font.name='微软雅黑'; r.font.bold=True
        r2=p.add_run(); r2.text=it
        r2.font.size=Pt(size); r2.font.color.rgb=color; r2.font.name='微软雅黑'
    return tb

def base(s,color=BG):
    rect(s,0,0,SW,SH,color)

def footer(s):
    PAGE[0]+=1
    connector(s,Inches(0.6),Inches(7.05),Inches(12.73),Inches(7.05),LINE,0.75)
    text(s,Inches(0.6),Inches(7.1),Inches(6),Inches(0.3),'新人阶段汇报  ·  项目价值分析 / 瓶颈明细',size=9,color=MUTED2)
    text(s,Inches(11.6),Inches(7.1),Inches(1.1),Inches(0.3),f'{PAGE[0]:02d}',size=9,color=MUTED2,align=PP_ALIGN.RIGHT)

def content_header(s,tag,title,sub=None):
    # 顶部细条
    rect(s,0,0,SW,Inches(0.22),PRIMARY)
    rect(s,0,Inches(0.22),Inches(3.2),Inches(0.05),ACCENT)
    # 左侧 section tag
    rrect(s,Inches(0.6),Inches(0.55),Inches(1.3),Inches(0.4),SOFT,line=None)
    text(s,Inches(0.6),Inches(0.6),Inches(1.3),Inches(0.3),tag,size=11,color=PRIMARY,bold=True,align=PP_ALIGN.CENTER)
    # 标题
    text(s,Inches(2.1),Inches(0.5),Inches(10.5),Inches(0.6),title,size=24,color=INK,bold=True)
    if sub: text(s,Inches(2.1),Inches(1.05),Inches(10.5),Inches(0.35),sub,size=11,color=MUTED)
    connector(s,Inches(0.6),Inches(1.5),Inches(12.73),Inches(1.5),LINE,0.75)

def card(s,x,y,w,h,accent=PRIMARY,fill=CARD,line=LINE):
    rrect(s,x,y,w,h,fill,line=line,lw=1.0,r=0.04)
    rect(s,x,y,Inches(0.09),h,accent)
    return

def point_circle(s,x,y,d,color,num=None):
    oval(s,x,y,d,d,color)
    if num is not None:
        text(s,x,y,d,d,num,size=12,color=WHITE,bold=True,align=PP_ALIGN.CENTER,anchor=MSO_ANCHOR.MIDDLE)

def stat_card(s,x,y,w,h,big,label,color=PRIMARY):
    card(s,x,y,w,h,accent=color)
    text(s,x+Inches(0.25),y+Inches(0.2),w-Inches(0.5),Inches(0.9),big,size=34,color=color,bold=True)
    text(s,x+Inches(0.25),y+Inches(1.05),w-Inches(0.5),Inches(0.6),label,size=11,color=MUTED)

def chip(s,x,y,t,color=PRIMARY,fill=None):
    w=Inches(0.12)+Emu(int(len(t)*95000))
    f=fill or SOFT
    rrect(s,x,y,w,Inches(0.34),f,line=None)
    text(s,x,y+Inches(0.04),w,Inches(0.3),t,size=10,color=color,bold=True,align=PP_ALIGN.CENTER)
    return w

def section_divider(num,title,sub=None):
    s=prs.slides.add_slide(BLANK)
    rect(s,0,0,SW,SH,PRIMARY)
    # 装饰大圆
    oval(s,Inches(9.8),Inches(-1.6),Inches(5.5),Inches(5.5),PRIME2)
    oval(s,Inches(11.0),Inches(3.6),Inches(3.2),Inches(3.2),RGBColor(0x16,0x3A,0x2C))
    # 橙色小条
    rect(s,Inches(0.9),Inches(2.95),Inches(0.7),Inches(0.08),ACCENT)
    # 大编号
    text(s,Inches(0.85),Inches(1.7),Inches(4),Inches(1.4),num,size=110,color=ACCENT2,bold=True)
    # 标题
    text(s,Inches(0.9),Inches(3.2),Inches(10),Inches(0.9),title,size=40,color=WHITE,bold=True)
    if sub: text(s,Inches(0.95),Inches(4.15),Inches(10),Inches(0.5),sub,size=16,color=RGBColor(0xC7,0xD2,0xFE))
    # 底部细线
    connector(s,Inches(0.9),Inches(6.6),Inches(5.5),Inches(6.6),RGBColor(0x3A,0x6B,0x5A),1.0)
    text(s,Inches(0.9),Inches(6.7),Inches(6),Inches(0.3),'新人阶段汇报  ·  2026.09',size=10,color=RGBColor(0x9C,0xA3,0xAF))
    return s
