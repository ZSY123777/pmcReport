import io
p=r"pva-service/src/main/java/com/pva/proddemand/PpExportZipPost.java"
s=io.open(p,encoding="utf-8",errors="replace").read()
lines=s.split("\n")
# 删除 275-277 的开头 /** 注释块（保留 278 起的真实 javadoc）
assert lines[274].strip()=="/**", lines[274]
assert lines[277].strip()=="/**", lines[277]
lines[274]="    /*"
lines[275]="     * Excel replaces a sheet whose row spans do not cover every cell."
lines[276]="     * ignoredErrors left over from the template still point at deleted rows."
lines[277]="     */"
io.open(p,"w",encoding="utf-8").write("\n".join(lines))
print("ok")
