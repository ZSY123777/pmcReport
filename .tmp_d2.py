p=r"pva-service/src/main/java/com/pva/proddemand/PpTemplateExporter.java"
src=open(p,encoding="utf-8").read()
lines=src.split("\n")
# 只在 baseRow 之后、mergeDiffMetaBlocks 之前这段里替换
start=None
for i,l in enumerate(lines):
    if "int baseRow = 0;" in l: start=i; break
end=None
for j in range(start, start+120):
    if "mergeDiffMetaBlocks" in lines[j]: end=j; break
print("range", start+1, end+1)
subs=[
 ("sheet.createRow(2)", "sheet.createRow(baseRow + 1)"),
 ("sheet.createRow(1)", "sheet.createRow(baseRow)"),
 ("sheet.createRow(3)", "sheet.createRow(baseRow + 2)"),
 ("mergeRegionWithBorder(sheet, 1, 1, 0, fixedCols - 1, headerStyle)", "mergeRegionWithBorder(sheet, baseRow, baseRow, 0, fixedCols - 1, headerStyle)"),
 ("mergeRegionWithBorder(sheet, 1, 1, fixedCols, totalCols - 1, headerWrapStyle)", "mergeRegionWithBorder(sheet, baseRow, baseRow, fixedCols, totalCols - 1, headerWrapStyle)"),
 ("mergeRegionWithBorder(sheet, 2, 2, base, base + 2, headerStyle)", "mergeRegionWithBorder(sheet, baseRow + 1, baseRow + 1, base, base + 2, headerStyle)"),
 ("final int filterHeaderRow = 3;", "final int filterHeaderRow = baseRow + 1;"),
 ("int dataStartRow = 4;", "int dataStartRow = baseRow + 3;"),
]
cnt={}
for k in range(start, end+1):
    for a,b in subs:
        if a in lines[k]:
            lines[k]=lines[k].replace(a,b)
            cnt[a]=cnt.get(a,0)+1
open(p,"w",encoding="utf-8",newline="\n").write("\n".join(lines))
for a,c in cnt.items(): print(f"  {c}x  {a}")
