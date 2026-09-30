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
RED=RGBColor(0xDC,0x26,0x26); YELLOW=RGBColor(0xFE,0xF3,0xC7)
LGREEN=RGBColor(0xDC,0xFC,0xE7); INDIGO=RGBColor(0xC7,0xD2,0xFE)
SLATE=RGBColor(0x94,0xA3,0xB8)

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

def text(s,x,y,w,h,t,size=14,color=NAVY,bold=False,align=PP_ALIGN.LEFT,font='微软雅黑'):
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
        r=p.add_run(); r.text='• '+it
        r.font.size=Pt(size); r.font.color.rgb=color; r.font.name='微软雅黑'
    return tb

def header(s,title,sub=None,idx=None):
    rect(s,0,0,SW,Inches(1.0),NAVY)
    rect(s,0,Inches(1.0),SW,Inches(0.06),BLUE)
    text(s,Inches(0.5),Inches(0.18),Inches(11),Inches(0.6),title,size=26,color=WHITE,bold=True)
    if sub: text(s,Inches(0.5),Inches(0.62),Inches(11),Inches(0.35),sub,size=12,color=INDIGO)
    if idx: text(s,Inches(12.2),Inches(0.32),Inches(1.0),Inches(0.4),idx,size=12,color=WHITE,align=PP_ALIGN.RIGHT)

def chip(s,x,y,t,fill=LBLUE,fg=BLUE):
    rect(s,x,y,Inches(1.6),Inches(0.34),fill)
    text(s,x,y+Inches(0.04),Inches(1.6),Inches(0.3),t,size=11,color=fg,align=PP_ALIGN.CENTER,bold=True)
