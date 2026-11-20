import io
p=r"pva-service/src/main/java/com/pva/proddemand/PpExportZipPost.java"
lines=io.open(p,encoding="utf-8",errors="replace").read().split("\n")
assert lines[277].strip()=="*/", lines[277]
assert lines[280].strip()=="*/", lines[280]
lines[277]="     * 过滤 workbook.xml 的 definedNames：删掉引用已不存在 sheet 或外部工作簿的命名区域。"
lines[278]="     * 不清的话 Excel 打开会报「已删除的记录: /xl/workbook.xml 部分的 命名区域（工作簿）」。"
lines[279]="     */"
del lines[280]
io.open(p,"w",encoding="utf-8").write("\n".join(lines))
print("done")
