# -*- coding: utf-8 -*-
from pptx import Presentation
from pptx.util import Inches, Pt, Emu
from pptx.dml.color import RGBColor
from pptx.enum.text import PP_ALIGN, MSO_ANCHOR
from pptx.enum.shapes import MSO_SHAPE
from pptx.oxml.ns import qn

# 米白底 + 绿/橙点缀
BG=RGBColor(0xFA,0xF7,0xF2)        # 米白
INK=RGBColor(0x1F,0x2A,0x37)       # 深墨
GREEN=RGBColor(0x2F,0x6B,0x52)     # 深绿
LGREEN=RGBColor(0xE8,0xF1,0xEC)    # 浅绿
ORANGE=RGBColor(0xE7,0x6F,0x51)    # 橙
LORANGE=RGBColor(0xFB,0xE9,0xE3)   # 浅橙
GRAY=RGBColor(0x5B,0x66,0x72)     # 中灰
LGRAY=RGBColor(0xEC,0xEF,0xF2)    # 浅灰线
MUTED=RGBColor(0x8A,0x94,0x9E)     # 弱灰
WHITE=RGBColor(0xFF,0xFF,0xFF)

prs=Presentation()
prs.slide_width=Inches(13.333); prs.slide_height=Inches(7.5)
SW,SH=prs.slide_width,prs.slide_height
BLANK=prs.slide_layouts[6]

def bg(s,color=BG):
    r=rect(s,0,0,SW,SH,color); return r

def rect(s,x,y,w,h,fill,line=None,lw=0.75):
    sh=s.shapes.add_shape(MSO_SHAPE.RECTANGLE,x,y,w,h)
    if fill is None: sh.fill.background()
    else: sh.fill.solid(); sh.fill.fore_color.rgb=fill
    if line is None: sh.line.fill.background()
    else: sh.line.color.rgb=line; sh.line.width=Pt(lw)
    sh.shadow.inherit=False
    return sh

def rrect(s,x,y,w,h,fill,line=None,lw=0.75):
    sh=s.shapes.add_shape(MSO_SHAPE.ROUNDED_RECTANGLE,x,y,w,h)
    try: sh.adjustments[0]=0.06
    except: pass
    if fill is None: sh.fill.background()
    else: sh.fill.solid(); sh.fill.fore_color.rgb=fill
    if line is None: sh.line.fill.background()
    else: sh.line.color.rgb=line; sh.line.width=Pt(lw)
    sh.shadow.inherit=False
    return sh

def line(s,x1,y1,x2,y2,color=LGRAY,lw=1.0):
    from pptx.enum.shapes import MSO_CONNECTOR
    c=s.shapes.add_connector(MSO_CONNECTOR.STRAIGHT,x1,y1,x2,y2)
    c.line.color.rgb=color; c.line.width=Pt(lw)
    return c

def text(s,x,y,w,h,t,size=14,color=INK,bold=False,align=PP_ALIGN.LEFT,font='微软雅黑',anchor=None):
    tb=s.shapes.add_textbox(x,y,w,h); tf=tb.text_frame; tf.word_wrap=True
    tf.margin_left=tf.margin_right=Pt(2); tf.margin_top=tf.margin_bottom=Pt(2)
    if anchor: tf.vertical_anchor=anchor
    for i,ln in enumerate(t.split('\n')):
        p=tf.paragraphs[0] if i==0 else tf.add_paragraph()
        p.alignment=align
        r=p.add_run(); r.text=ln
        r.font.size=Pt(size); r.font.bold=bold; r.font.color.rgb=color; r.font.name=font
    return tb

def bullets(s,x,y,w,h,items,size=14,color=INK,gap=6,marker='—'):
    tb=s.shapes.add_textbox(x,y,w,h); tf=tb.text_frame; tf.word_wrap=True
    for i,it in enumerate(items):
        p=tf.paragraphs[0] if i==0 else tf.add_paragraph()
        p.space_after=Pt(gap)
        r=p.add_run(); r.text=marker+'  '+it
        r.font.size=Pt(size); r.font.color.rgb=color; r.font.name='微软雅黑'
    return tb

def num_label(s,x,y,num,color=GREEN):
    # 大号章节序号
    text(s,x,y,Inches(1.2),Inches(0.9),num,size=40,color=color,bold=True)
