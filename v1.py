# -*- coding: utf-8 -*-
"""浅色科幻风模板：白底 + 青蓝 + 点线粒子 + 全息圆环 + 几何线"""
from pptx import Presentation
from pptx.util import Inches, Pt, Emu
from pptx.dml.color import RGBColor
from pptx.enum.text import PP_ALIGN, MSO_ANCHOR
from pptx.enum.shapes import MSO_SHAPE, MSO_CONNECTOR
import math, random

# 配色
BG     = RGBColor(0xF5,0xF9,0xFC)   # 极浅蓝白
BG2    = RGBColor(0xFF,0xFF,0xFF)
INK    = RGBColor(0x0F,0x1E,0x33)   # 深夜蓝墨
CYAN   = RGBColor(0x08,0x91,0xB2)   # 深青
CYAN2  = RGBColor(0x06,0xB6,0xD4)   # 亮青
BLUE   = RGBColor(0x25,0x63,0xEB)   # 蓝
LBLUE  = RGBColor(0xE0,0xF2,0xFE)   # 浅蓝
INDIGO = RGBColor(0x43,0x3B,0x8C)   # 靛
AMBER  = RGBColor(0xF5,0x9E,0x0B)   # 琥珀点缀
SLATE  = RGBColor(0x47,0x55,0x69)
MUTED  = RGBColor(0x7C,0x89,0x9A)
HAIR   = RGBColor(0xD8,0xE3,0xEE)   # 浅蓝线
DOT    = RGBColor(0xC9,0xDD,0xEC)   # 点
WHITE  = RGBColor(0xFF,0xFF,0xFF)

prs=Presentation()
prs.slide_width=Inches(13.333); prs.slide_height=Inches(7.5)
# 修复 python-pptx 默认 type=screen4x3 与 16:9 尺寸冲突导致 PowerPoint 提示修复
from pptx.oxml.ns import qn as _qn
_sldSz=prs._element.find(_qn('p:sldSz'))
if _sldSz is not None and 'type' in _sldSz.attrib:
    del _sldSz.attrib['type']
SW,SH=prs.slide_width,prs.slide_height
BLANK=prs.slide_layouts[6]
PAGE=[0]

def _ns(sh): sh.shadow.inherit=False

def shp(s,x,y,w,h,kind,fill=None,line=None,lw=0.75):
    sh=s.shapes.add_shape(kind,x,y,w,h)
    if fill is None: sh.fill.background()
    else: sh.fill.solid(); sh.fill.fore_color.rgb=fill
    if line is None: sh.line.fill.background()
    else: sh.line.color.rgb=line; sh.line.width=Pt(lw)
    _ns(sh); return sh

def rect(s,x,y,w,h,fill=None,line=None,lw=0.75):
    return shp(s,x,y,w,h,MSO_SHAPE.RECTANGLE,fill,line,lw)
def rrect(s,x,y,w,h,fill=None,line=None,lw=0.75,r=0.05):
    sh=shp(s,x,y,w,h,MSO_SHAPE.ROUNDED_RECTANGLE,fill,line,lw)
    try: sh.adjustments[0]=r
    except: pass
    return sh
def oval(s,x,y,w,h,fill=None,line=None,lw=0.75):
    return shp(s,x,y,w,h,MSO_SHAPE.OVAL,fill,line,lw)
def ring(s,x,y,w,h,color=CYAN,lw=1.0):
    return oval(s,x,y,w,h,fill=None,line=color,lw=lw)
def conn(s,x1,y1,x2,y2,color=HAIR,lw=0.75):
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

def base(s,grad=True):
    rect(s,0,0,SW,SH,BG)
    if grad:
        # 右上角浅蓝光晕
        oval(s,Inches(9.5),Inches(-2.0),Inches(6.5),Inches(6.5),RGBColor(0xEC,0xF6,0xFD))
        oval(s,Inches(10.8),Inches(-1.2),Inches(4.0),Inches(4.0),RGBColor(0xDD,0xEE,0xFA))

def dot_grid(s,x0,y0,cols,rows,gap=Inches(0.32),color=DOT,dot=Inches(0.05)):
    for i in range(cols):
        for j in range(rows):
            oval(s,x0+i*gap,y0+j*gap,dot,dot,color)

def particle_field(s,x,y,w,h,n=18,seed=7):
    rnd=random.Random(seed)
    pts=[(x+rnd.random()*w, y+rnd.random()*h) for _ in range(n)]
    for px,py in pts:
        oval(s,px,py,Inches(0.06),Inches(0.06),CYAN2)
    # 连几条线
    for k in range(0,n,3):
        a=pts[k]; b=pts[(k+3)%n]
        conn(s,a[0],a[1],b[0],b[1],RGBColor(0xAE,0xCF,0xE4),0.5)

def holograph(s,cx,cy,r,color=CYAN,lw=0.75):
    # 同心圆 + 十字线
    for i,rr in enumerate([r,r*0.7,r*0.4]):
        ring(s,cx-rr,cy-rr,rr*2,rr*2,RGBColor(0xAE,0xCF,0xE4) if i else color,lw)
    conn(s,cx-r,cy,cx+r,cy,RGBColor(0xAE,0xCF,0xE4),0.5)
    conn(s,cx,cy-r,cx,cy+r,RGBColor(0xAE,0xCF,0xE4),0.5)

def page_header(s,tag,title,sub=None):
    PAGE[0]+=1
    # 顶部细色条 + 标签
    rect(s,0,0,Inches(0.12),SH,CYAN)  # 左侧竖条
    text(s,Inches(0.6),Inches(0.5),Inches(3),Inches(0.3),tag,size=11,color=CYAN,bold=True)
    # 标题前小方块
    rect(s,Inches(0.6),Inches(0.95),Inches(0.22),Inches(0.22),CYAN)
    text(s,Inches(0.95),Inches(0.85),Inches(11),Inches(0.6),title,size=26,color=INK,bold=True)
    if sub: text(s,Inches(0.95),Inches(1.45),Inches(11),Inches(0.35),sub,size=12,color=MUTED)
    conn(s,Inches(0.6),Inches(1.95),Inches(12.73),Inches(1.95),HAIR,0.75)
    # 右上页码 + 装饰
    text(s,Inches(11.8),Inches(0.5),Inches(0.9),Inches(0.3),f'· {PAGE[0]:02d} ·',size=11,color=MUTED,align=PP_ALIGN.RIGHT)
    ring(s,Inches(12.0),Inches(0.62),Inches(0.18),Inches(0.18),CYAN,0.75)

def list_items(s,x,y,w,h,items,size=13,gap=10,marker='▸',mcolor=CYAN):
    tb=s.shapes.add_textbox(x,y,w,h); tf=tb.text_frame; tf.word_wrap=True
    first=True
    for it in items:
        p=tf.paragraphs[0] if first else tf.add_paragraph(); first=False
        p.space_after=Pt(gap)
        r=p.add_run(); r.text=marker+'  '
        r.font.size=Pt(size); r.font.color.rgb=mcolor; r.font.bold=True; r.font.name='微软雅黑'
        r2=p.add_run(); r2.text=it
        r2.font.size=Pt(size); r2.font.color.rgb=INK; r2.font.name='微软雅黑'
    return tb

def card(s,x,y,w,h,accent=CYAN,fill=WHITE,line=HAIR):
    rrect(s,x,y,w,h,fill,line=line,lw=1.0,r=0.04)
    rect(s,x,y,Inches(0.08),h,accent)
    return

def stat_card(s,x,y,w,h,big,label,desc,accent=CYAN):
    card(s,x,y,w,h,accent=accent)
    text(s,x+Inches(0.3),y+Inches(0.2),w-Inches(0.5),Inches(0.85),big,size=38,color=accent,bold=True)
    conn(s,x+Inches(0.3),y+Inches(1.05),x+Inches(1.5),y+Inches(1.05),accent,1.2)
    text(s,x+Inches(0.3),y+Inches(1.15),w-Inches(0.5),Inches(0.4),label,size=13,color=INK,bold=True)
    text(s,x+Inches(0.3),y+Inches(1.6),w-Inches(0.5),h-Inches(1.7),desc,size=11,color=SLATE,space=4)
