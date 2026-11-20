p=r"pva-service/src/main/java/com/pva/proddemand/PpTemplateExporter.java"
src=open(p,encoding="utf-8").read()
lines=src.split("\n")
# 删除第 774-789 行（1-based），即 index 773..788
start=None
for i,l in enumerate(lines):
    if "Row titleRow = sheet.createRow(0);" in l:
        start=i; break
print("titleRow at", start+1)
# 找到 titleRow.setHeightInPoints(24f); 那一行
end=None
for j in range(start, start+25):
    if "titleRow.setHeightInPoints" in lines[j]:
        end=j; break
print("end at", end+1)
new_block=[
"        // 按需求去掉标题行与分组行：表头直接从第 1 行开始，差异明细紧随其后。",
"        int baseRow = 0;",
]
lines[start:end+1]=new_block
open(p,"w",encoding="utf-8",newline="\n").write("\n".join(lines))
print("removed")
