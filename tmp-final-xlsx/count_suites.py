# -*- coding: utf-8 -*-
from collections import Counter

text = r'''RD	低速率	李小龙	500248-2	马敏	SM	EML	100G QSFP28 DR1 Gen4,EML	100G QSFP28 DR1 Gen4.0&100G QSFP28 FR1 Gen4.0&100G QSFP28 LR1 Gen4.0	677&699&国际others	Lumtuemen B5 DFB+SIFO PD	0	0	0	0	0		
RD	800G	李小龙	500650-2	马敏	SM	SIP	800G OSFP112 AOC Gen2,Sipho	800G OSFP112 USRO Gen2.0 SiP	688	大力神的DSP+D812	0	0	0	0	0		
RD	800G	李小龙	500650-2	马敏	SM	SIP	800G OSFP112 AOC Gen2,Sipho	800G OSFP112 USRO Gen2.0 SiP	688	大力神的DSP+D812	0	0	0	0	0		
RD	800G	李小龙	500650-2	马敏	SM	SIP	800G OSFP112 AOC Gen2,Sipho	800G OSFP112 USRO Gen2.0 SiP	688	大力神的DSP+D812	0	0	0	0	0		
RD	800G	李小龙	500650-2	马敏	SM	SIP	800G OSFP112 AOC Gen2,Sipho	800G OSFP112 USRO Gen3.0 SiP	688	大力神的DSP+D812	0	0	0	0	0		
RD	800G	李小龙	500650-2	马敏	SM	SIP	800G OSFP112 AOC Gen2,Sipho	800G OSFP112 USRO Gen3.0 SiP	688	大力神的DSP+D812	0	0	0	0	0		
RD	800G	李小龙	500650-2	马敏	SM	SIP	800G OSFP112 AOC Gen2,Sipho	800G OSFP112 USRO Gen3.0 SiP	688	大力神的DSP+D812	0	0	0	0	0		
RD	1.6T	穆园园	500603-2	范婷婷	SM	SIP	1.6T OSFP224 2xFR4 Gen2,Siph	1.6T OSFP224 2xFR4 Gen2.0 SiP	699	Sian3+F821+IHS							
RD	1.6T	穆园园	500603-2	范婷婷	SM	SIP	1.6T OSFP224 2xFR4 Gen2,Siph	1.6T OSFP224 2xFR4 Gen2.0 SiP	699	Sian3+F821+RHS							
RD	1.6T	穆园园	500603-2	范婷婷	SM	SIP	1.6T OSFP224 2xFR4 Gen2,Siph	1.6T OSFP224 2xFR4 Gen2.0 SiP	633+国际other	Sian3+F821+IHS							
RD	1.6T	穆园园	500603-2	范婷婷	SM	SIP	1.6T OSFP224 2xFR4 Gen2,Siph	1.6T OSFP224 2xFR4 Gen2.0 SiP	633+国际other	Sian3+F821+RHS							
RD	1.6T	穆园园	500603-2	范婷婷	SM	SIP	1.6T OSFP224 2xFR4 Gen2,Siph	1.6T OSFP224 2xFR4 Gen2.0 SiP	611	Sian3+F821+RHS							
RD	800G	乔元浩	500602-1	范婷婷	SM	SIP	0.8T OSFP112 DR4 Siph	0.8T OSFP112 DR4 Gen1.0 SiP w/Sian1B	678	Sian1 C+D821+IHS							
RD	800G	乔元浩	500602-1	范婷婷	SM	SIP	0.8T OSFP112 DR4 Siph	0.8T OSFP112 DR4 Gen1.0 SiP w/Sian1B	688	Sian1 C+D821+IHS							
RD	800G	乔元浩	500602-1	范婷婷	SM	SIP	0.8T OSFP112 DR4 Siph	0.8T OSFP112 DR4 Gen1.0 SiP w/Sian1B	603+国际others	Sian1 C+D821+IHS							
RD	800G	乔元浩	500602-1	范婷婷	SM	SIP	0.8T OSFP112 DR4 Siph	0.8T OSFP112 DR4 Gen1.0 SiP w/Sian1B RHS	678	Sian1 C+D821+RHS							
RD	800G	乔元浩	500602-1	范婷婷	SM	SIP	0.8T OSFP112 DR4 Siph	0.8T OSFP112 DR4 Gen1.0 SiP w/Petra	666	Petra+D821							
RD	800G	穆园园	500632-1	范婷婷	SM	SIP	0.8T OSFP112 FR4+ 4km,Sipho	0.8T OSFP112 FR4+ 4km,Sipho	666	Sumitiomo LD+F821 PIC							
RD	1.6T	何金霞	500634-1	范婷婷	SM	SIP	1.6T OSFP224 FR4.2 BiDi,Sipho	1.6T OSFP224 FR4.2 BiDi Gen1.0 SiP	688	Sian3+F2.2 PIC							
RD	800G	何金霞	500613-2	范婷婷	SM	SIP	0.8T OSFP112 FR2.2 BiDi,Sipho	0.8T OSFP112 FR2.2 BiDi Gen1.0 SiP	688	SianG-1+F821 PIC							
RD	800G	何金霞	500613-2	范婷婷	SM	SIP	0.8T OSFP112 FR2.2 BiDi,Sipho	0.8T OSFP112 FR2.2 BiDi Gen1.0 SiP	688	SianG-2+F821 PIC							
RD	400G	乔元浩	500259-3	左洪芹	MM	MM	400G QSFP-DD SR4.2 Gen3	400G QSFP-DD SR4.2 Gen3.0	677&国际others	Marvell TIA&Driver+BRCM VCSEL&PD	0	0	0	0	0	0.81	
RD	400G	李小龙	500488-1	左洪芹	MM	MM	400G QSFP-DD SR4 GEN1	400G QSFP-DD VR4 Gen1.0	677&国际others	Marvell Driver+ TIA+Brcm Vcsel +IIVI PD	0	0	0	0	0	0.9600000000000012	
RD	800G	穆园园	500494-4	左洪芹	SM	AOC	800G OSFP to 2x400G QDD DR4 AOC(siph)	800G OSFP to 2x400G QSFP-DD AOC Gen1.0 SiP	822	800G OSFP PSM8 (yj)模块+400G QSFP-DD DR4 (yj)模块	0	0	0	0	0	0.94	
RD	800G	乔元浩	500341-2	左洪芹	SM	EML	800G OSFP CDGR4+ Gen2	800G OSFP CDGR4+ Gen2.0 EML	666	Lumentun B5+GCS PD	0	0	0	0	0	0.82	
RD	400G	乔元浩	500493-1	左洪芹	MM	AOC	400G QSFP112 to QSFP-DD AOC	400G QSFP112 DR4 to QSFP-DD DR4 AOC Gen1.0 SiP	822	400G Q112 DR4 模块+400G QSFP-DD DR4 模块	0	0	0	0	0	0.93	
RD	3.2T	穆园园	500697-1	左洪芹	SM	SIP	3.2T NPO 2DR8 ILS w/JDM,Sipho	3.2T NPO 2DR8 ILS Gen1.0 SiP w/JDM	699	0						0.66	-
RD	1.6T	李小龙	500694-1	王月娟	SM	EML	1.6T OSFP224 2xFR4 Gen1,EML	1.6T OSFP224 2xFR4 Gen1.0 EML	699	2KM	0	654	0	0	0	77.64%	
RD	1.6T	穆园园	500603-2	Nova	SM	SIP	1.6T OSFP224 2xFR4 Gen2,Siph	1.6T OSFP224 2xFR4 Gen2.0 SiP RHS w/Ara A1	678	ARA+F821+RHS	0	0	0	0	0	0.8	F821
RD	6.4T	乔元浩	500536-2	Nova	SM	大光源	ELSFP w/JDM	ELSFP Gen1.0 w/JDM	699	Lumentum 30mw laser	0	0	0	0	0	0.71	
RD	3.2T	乔元浩	500647-1	Nova	SM	CPO	Fiber kit	Fiber kit Gen1.0 SiP	699	FC FA	0	0	0	0	0	0.61	
RD	3.2T	乔元浩	500647-1	Nova	SM	CPO	Fiber kit	Fiber Kit Gen1.0 w/MMC	699	Fiber KIT(MMC East)	0	0	0	0	0	0.61	
RD	3.2T	乔元浩	500647-1	Nova	SM	CPO	Fiber kit	Fiber Kit Gen1.0 w/MMC	699	Fiber KIT(MMC South)	0	0	0	0	0	0.61	
RD	3.2T	乔元浩	500647-1	Nova	SM	CPO	Fiber kit	Fiber Kit Gen1.0 w/MMC	699	Fiber KIT(MMC West)	0	0	0	0	0	0.61	
RD	3.2T	乔元浩	500647-1	Nova	SM	CPO	Fiber kit	Fiber Kit Gen1.0 w/MMC	699	Fiber KIT(MMC North)	0	0	0	0	0	0.61	
RD	3.2T	乔元浩	500647-1	Nova	SM	CPO	Fiber kit	Fiber Kit Gen1.0 w/VFI	699	Fiber KIT(VFI East)	0	0	0	0	0	0.61	
RD	3.2T	乔元浩	500647-1	Nova	SM	CPO	Fiber kit	Fiber Kit Gen1.0 w/VFI	699	Fiber KIT(VFI South)	0	0	0	0	0	0.61	
RD	3.2T	乔元浩	500647-1	Nova	SM	CPO	Fiber kit	Fiber Kit Gen1.0 w/VFI	699	Fiber KIT(VFI West)	0	0	0	0	0	0.61	
RD	3.2T	乔元浩	500647-1	Nova	SM	CPO	Fiber kit	Fiber Kit Gen1.0 w/VFI	699	Fiber KIT(VFI North)	0	0	0	0	0	0.61	
RD	800G	李小龙	500598-1	Nova	SM	SIP	800G OSFP 2xFR4 Sipho LPO	800G OSFP 2xFR4 LPO Gen1.0 SiP	678	Ara-A1+F821  IHS	0	0	0	0	0	0.71	F821
RD	1.6T	穆园园	500633-1	Nova	SM	SIP	1.6T OSFP224 2xFR4+ 4km,Sipho	1.6T OSFP224 2xFR4+ 4km Gen1.0 SiP	666	Ara-A1+F821  IHS	0	0	0	0	0	0.7	F821
RD	1.6T	穆园园	500603-2	Nova	SM	SIP	1.6T OSFP224 2xFR4 Gen2,Siph	1.6T OSFP224 2xFR4 Gen2.0 SiP RHS w/Ara2	699	Ara2+F821	0	0	0	0	0	0.8	F821
RD	800G	李小龙	500600-1-1Y	Nova	SM	SIP	800G OSFP112 LPO to 2x400G QSFP112 LPO AOC,Sipho	800G OSFP112 LPO to 2x400G QSFP112 LPO AOC Gen1.0 SiP	618	D820 IHS	0	0	0	0	0	0.83	D820
RD	6.4T	乔元浩	500701-1	Nova	SM	大光源	ELSFP16 w/ODM	ELSFP16 Gen1.0 w/ODM									
RD	6.4T	穆园园	500684-1	王楠楠	SM	SIP	6.4T NPO 4DR8 ILS Gen1,Sipho	6.4T NPO ILS Gen1.0,Sip	655+Others	11269+D2020	0	0	0	0	0	65%	D2020*2
RD	PCIe	何金霞	500685-2	王楠楠	SM	SIP	PCIe7 NPO ILS Gen1.1,Sipho	PCIe7 NPO ILS Gen1.1,Sip	688	2F20-T+2F20-T	0	0	0	0	0	65%	"2F20-T*2
2F20-T*2"
RD	PCIe	何金霞	500685-3	王楠楠	SM	SIP	PCIe7 NPO ILS Gen2,Sipho	PCIe7 NPO ILS Gen2,Sip	688	2F20-T/R	0	0	0	0	0	65%	2F20-T/R
RD	1.6T	乔元浩	500522-5	王楠楠	SM	SIP	1.6T OSFP224 2xDR4 Gen3,Sipho	8x200G OSFP224 2xDR4 Gen3.0 SiP	699	S1	0	0	0	0	0	80%	D821+R820
RD	800G	何金霞	500606-2	王楠楠	SM	SIP	4x200G OSFP224 DR4 Gen2,Sipho	4x200G OSFP224 DR4 FRO Gen2.0 SiP	699	N1	0	0	0	0	0	80%	D821+Arcus
RD	1.6T	乔元浩	500522-4	王楠楠	SM	SIP	8x200G OSFP224 2xDR4 Gen2,Sipho	8x200G OSFP224 2xDR4 Gen2.0 SiP w/Arcus2	699	N9	0	0	0	0	0	80%	D821+Arcus
RD	1.6T	乔元浩	500522-4	王楠楠	SM	SIP	8x200G OSFP224 2xDR4 Gen2,Sipho	8x200G OSFP224 2xDR4 Gen2.0 SiP RHS w/Arcus2	699	N10	0	0	0	0	0	80%	D821+Arcus
RD	3.2T	穆园园	500653-2	张林锋	SM	SIP	3.2T MBOM	3.2T MBOM LPO Pigtail Gen1.0 SiP	699	D2020+Pigtail	0	540	0	0	1995	80%	D2020
RD	1.6T	李小龙	500629-1	屠苏聪	SM	EML	1.6T OSFP224 VM8,EML	1.6T OSFP224 VM8 Gen1.0 EML	666	Ara A0+11264TIA						80%	
RD	1.6T	李小龙	500523-1	屠苏聪	SM	EML	8x200G OSFP224 ZFR8-1&-2	8x200G OSFP224 ZFR8-1 Gen1.0	666	Ara A0+准直器OB半成品						83%	
RD	1.6T	李小龙	500523-1	屠苏聪	SM	EML	8x200G OSFP224 ZFR8-1&-2	8x200G OSFP224 ZFR8-2 Gen1.0	666	Ara A0+准直器OB半成品						83%	
RD	1.6T	李小龙	500523-1	屠苏聪	SM	EML	8x200G OSFP224 ZFR8-1&-2	8x200G OSFP224 ZFR8-1 Gen1.0 w/AraX 130GB	666	Ara AX+1834TIA+准直器OB半成品-130GB						75%	
RD	1.6T	李小龙	500523-1	屠苏聪	SM	EML	8x200G OSFP224 ZFR8-1&-2	8x200G OSFP224 ZFR8-2 Gen1.0 w/AraX 130GB	666	Ara AX+1834TIA+准直器OB半成品-130GB						75%	
RD	1.6T	李小龙	500523-1	屠苏聪	SM	EML	8x200G OSFP224 ZFR8-1&-2	8x200G OSFP224 ZFR8-2 Gen1.0 w/AraX	666	Ara AX+1834TIA+准直器OB半成品-115GB						75%	
RD	1.6T	李小龙	500523-1	屠苏聪	SM	EML	8x200G OSFP224 ZFR8-1&-2	8x200G OSFP224 ZFR8-1 Gen1.0 w/AraX	666	Ara AX+1834TIA+准直器OB半成品-115GB						75%	
RD	1.6T	李小龙	500597-1	屠苏聪	SM	EML	1.6T OSFP224 2xGR4	1.6T OSFP224 2xGR4 Gen1.0	666	0						75%	
RD	1.6T	李小龙	500597-2	屠苏聪	SM	EML	1.6T OSFP224 2xGR4 Gen2,EML	1.6T OSFP224 2xGR4 Gen2.0 EML	666	0						75%	
RD	800G	何金霞	530002	孙海霞	SM	SIP	Coherent Lite Series	Coherent-800G OSFP DCO LR Gen1.0	688	0	0	0	0	0	0	0.9	
RD	12.8T	RD	500631-1	付海飞	SM	XPO	12.8T XPO 8VM8 FRO,Sipho	12.8T XPO 8VM8 FRO Gen1.0 SiP	666	Ara1+V1620	0	0	0	0	0	60%	V1620
RD	12.8T	RD	500631-2	付海飞	SM	XPO	12.8T XPO 8DR8 TRO,Sipho	12.8T XPO 8DR8 TRO Gen1.0 SiP	666	Ara-T+D821	0	0	0	0	0	60%	D821
RD	1.6T	RD	500699-1	付海飞	SM	TFLN	1.6T OSFP224 2xFR4+ 6km,TFLN	1.6T OSFP224 2xFR4+ 6km Gen1.0 TFLN	666	Ara1+LF820 (B2LF)	0	0	0	0	29999	75%	LF820 (B2LF)
RD	800G	穆园园	500612-1	范婷婷	SM	SIP	0.8T OSFP112 FR4,Siph	0.8T OSFP112 FR4 Gen1.0 SiP	678	Sian1 B0+F821						85%	F821
RD	800G	穆园园	500612-1	范婷婷	SM	SIP	0.8T OSFP112 FR4,Siph	0.8T OSFP112 FR4 Gen1.0 SiP	国际Others	Sian1 B0+F821						85%	F821
'''

# Fix: the multiline quoted cell for 500685-2 may break - use user's pasted lines from message instead via counting tabs
lines = [ln for ln in text.splitlines() if ln.strip()]
print('line_count', len(lines))

# product key: 大机种(8), 机种(9), 客户(10), 配置(11) — 0-based cols after split
# Headers: 部门 速率 量产PC 项目号 RD/智禾PC SM/MM 平台 大机种 机种-DP/MRP 客户 配置 ...
full_keys = []
four_keys = []
proj_cfg = []
for i, ln in enumerate(lines, 1):
    cols = ln.split('\t')
    while len(cols) < 12:
        cols.append('')
    # normalize NBSP
    cols = [c.replace('\xa0', ' ').strip() for c in cols]
    fk = tuple(cols[:18])  # project info-ish
    four = (cols[7], cols[8], cols[9], cols[10])  # 大机种 机种 客户 配置
    pc = (cols[3], cols[8], cols[9], cols[10])  # 项目号+机种+客户+配置
    full_keys.append(fk)
    four_keys.append(four)
    proj_cfg.append(pc)

print('unique full[:18]', len(set(full_keys)))
print('unique four-key', len(set(four_keys)))
print('unique 项目号+机种+客户+配置', len(set(proj_cfg)))

c = Counter(four_keys)
dups = [(k, n) for k, n in c.items() if n > 1]
print('dup four-key groups', len(dups), 'extra rows', sum(n-1 for k,n in dups))
for k, n in sorted(dups, key=lambda x: -x[1])[:15]:
    print(n, 'x', k)

c2 = Counter(full_keys)
exact = [(k,n) for k,n in c2.items() if n>1]
print('exact dup groups', len(exact), 'extra', sum(n-1 for k,n in exact))
for k,n in exact:
    print(n, 'x 项目号', k[3], '机种', k[8][:40] if k[8] else '', '客户', k[9], '配置', k[10][:30] if k[10] else '')
