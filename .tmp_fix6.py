import io
p=r"pva-service/src/main/java/com/pva/proddemand/PpExportZipPost.java"
lines=io.open(p,encoding="utf-8",errors="replace").read().split("\n")
# 274 行是乱码注释(/** ... */) -> 删除；275 保持 /*
assert lines[273].strip().startswith("/**"), lines[273]
del lines[273]
# 现在 340 应为 '     */' 孤立
idx=None
for i in range(330,350):
    if lines[i].strip()=="*/": idx=i; break
assert idx is not None
print("orphan at", idx+1, repr(lines[idx-1]))
del lines[idx]
io.open(p,"w",encoding="utf-8").write("\n".join(lines))
print("done")
