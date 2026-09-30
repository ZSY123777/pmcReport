# -*- coding: utf-8 -*-
"""极简编辑风模板：白底 + 青色 + 琥珀 + 大留白 + 细线"""
from pptx import Presentation
from pptx.util import Inches, Pt, Emu
from pptx.dml.color import RGBColor
from pptx.enum.text import PP_ALIGN, MSO_ANCHOR
from pptx.enum.shapes import MSO_SHAPE, MSO_CONNECTOR

# 配色
BG     = RGBColor(0xFF,0xFF,0xFF)
INK    = RGBColor(0x18,0x1F,0x26)   # 近黑
TEAL   = RGBColor(0x0D,0x76,0x6A)   # 深青
TEAL2  = RGBColor(0x99,0xC7,0xC1)   # 浅青
AMBER  = RGBColor(0xB4,0x53,0x09)   # 琥珀
AMBER2 = RGBColor(0xFE,0xE6,0xD3)   # 浅琥珀
SLATE  = RGBColor(0x47,0x55,0x69)   # 中灰
MUTED  = RGBColor(0x8A,0x94,0x9E)   # 弱灰
HAIR   = RGBColor(0xE6,0xE8,0xEB)   # 发丝线
SOFT   = RGBColor(0xF6,0xF7,0xF9)   # 极浅灰
WHITE  = RGBColor(0xFF,0xFF,0xFF)
WMTX   = RGBColor(0xF1,0xF3,0xF5)   # 水印灰

prs=Presentation()
prs.slide_width=Inches(13.333); prs.slide_height=Inches(7.5)
SW,SH=prs.slide_width,prs.slide_height
BLANK=prs.slide_layouts[6]
PAGE=[0]

def _ns(sh): sh.shadow.inherit=False

def rect(s,x,y,w,h,fill=None,line=None,lw=0.75,shape=MSO_SHAPE.RECTANGLE):
    sh=s.shapes.add_shape(shape,x,y,w,h)
    if fill is None: sh.fill.background()
    else: sh.fill.solid(); sh.fill.fore_color.rgb=fill
    if line is None: sh.line.fill.background()
    else: sh.line.color.rgb=line; sh.line.width=Pt(lw)
    _ns(sh); return sh

def rrect(s,x,y,w,h,fill=None,line=None,lw=0.75,r=0.04):
    sh=rect(s,x,y,w,h,fill,line,lw,MSO_SHAPE.ROUNDED_RECTANGLE)
    try: sh.adjustments[0]=r
    except: pass
    return sh

def oval(s,x,y,w,h,fill=None,line=None,lw=0.75):
    return rect(s,x,y,w,h,fill,line,lw,MSO_SHAPE.OVAL)

def hair(s,x1,y1,x2,y2,color=HAIR,lw=0.75):
    c=s.shapes.add_connector(MSO_CONNECTOR.STRAIGHT,x1,y1,x2,y2)
    c.line.color.rgb=color; c.line.width=Pt(lw); return c

def text(s,x,y,w,h,t,size=14,color=INK,bold=False,align=PP_ALIGN.LEFT,
         font='微软雅黑',anchor=None,space=None,italic=False):
    tb=s.shapes.add_textbox(x,y,w,h); tf=tb.text_frame; tf.word_wrap=True
    tf.margin_left=tf.margin_right=Pt(2); tf.margin_top=tf.margin_bottom=Pt(2)
    if anchor: tf.vertical_anchor=anchor
    for i,ln in enumerate(t.split('\n')):
        p=tf.paragraphs[0] if i==0 else tf.add_paragraph()
        p.alignment=align
        if space: p.space_after=Pt(space)
        r=p.add_run(); r.text=ln
        r.font.size=Pt(size); r.font.bold=bold; r.font.italic=italic
        r.font.color.rgb=color; r.font.name=font
    return tb

def rich(s,x,y,w,h,parts,size=13,gap=8):
    # parts: list of (text, color, bold) ; marker prefix
    tb=s.shapes.add_textbox(x,y,w,h); tf=tb.text_frame; tf.word_wrap=True
    for i,(t,c,b) in enumerate(parts):
        p=tf.paragraphs[0] if i==0 else tf.add_paragraph()
        p.space_after=Pt(gap)
        r=p.add_run(); r.text=t
        r.font.size=Pt(size); r.font.color.rgb=c; r.font.bold=b; r.font.name='微软雅黑'
    return tb

def list_items(s,x,y,w,h,items,size=13,gap=10,marker='—',mcolor=TEAL):
    tb=s.shapes.add_textbox(x,y,w,h); tf=tb.text_frame; tf.word_wrap=True
    for it in items:
        p=tf.paragraphs[0] if 'first' not in dir() else tf.add_paragraph()
    tf=tb.text_frame; tf.clear()
    first=True
    for it in items:
        p=tf.paragraphs[0] if first else tf.add_paragraph(); first=False
        p.space_after=Pt(gap)
        r=p.add_run(); r.text=marker+'   '
        r.font.size=Pt(size); r.font.color.rgb=mcolor; r.font.bold=True; r.font.name='微软雅黑'
        r2=p.add_run(); r2.text=it
        r2.font.size=Pt(size); r2.font.color.rgb=INK; r2.font.name='微软雅黑'
    return tb

def base(s,color=BG): rect(s,0,0,SW,SH,color)

def page_header(s,tag,title,sub=None):
    PAGE[0]+=1
    # 顶部留白 + 左侧标签
    text(s,Inches(0.7),Inches(0.55),Inches(2),Inches(0.3),tag,size=11,color=TEAL,bold=True)
    # 标题
    text(s,Inches(0.7),Inches(0.85),Inches(11.9),Inches(0.7),title,size=28,color=INK,bold=True)
    if sub: text(s,Inches(0.7),Inches(1.5),Inches(11.9),Inches(0.35),sub,size=12,color=MUTED)
    hair(s,Inches(0.7),Inches(2.0),Inches(12.63),Inches(2.0),HAIR,0.75)
    # 页码
    text(s,Inches(12.0),Inches(0.55),Inches(0.7),Inches(0.3),f'{PAGE[0]:02d}',size=11,color=MUTED,align=PP_ALIGN.RIGHT)

def watermark(s,txt,x,y,size=160,color=WMTX):
    text(s,x,y,Inches(6),Inches(2.5),txt,size=size,color=color,bold=True)

def value_card(s,x,y,w,h,num,label,desc,accent=TEAL):
    # 极简：顶部大数字 + 细线 + 标签 + 描述
    text(s,x,y,w,Inches(0.9),num,size=40,color=accent,bold=True)
    hair(s,x,y+Inches(1.0),x+w,y+Inches(1.0),accent,1.2)
    text(s,x,y+Inches(1.1),w,Inches(0.4),label,size=14,color=INK,bold=True)
    text(s,x,y+Inches(1.55),w,h-Inches(1.55),desc,size=11,color=SLATE,space=4)

def mini_card(s,x,y,w,h,title,body,accent=TEAL):
    # 细线边框，无填充
    rrect(s,x,y,w,h,fill=WHITE,line=HAIR,lw=1.0,r=0.03)
    rect(s,x,y,Inches(0.06),h,accent)  # 左细条
    text(s,x+Inches(0.25),y+Inches(0.18),w-Inches(0.4),Inches(0.4),title,size=14,color=accent,bold=True)
    text(s,x+Inches(0.25),y+Inches(0.62),w-Inches(0.4),h-Inches(0.7),body,size=11,color=SLATE,space=4)
