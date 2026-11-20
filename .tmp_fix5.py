import io
p=r"pva-service/src/main/java/com/pva/proddemand/PpExportZipPost.java"
lines=io.open(p,encoding="utf-8",errors="replace").read().split("\n")
for i in range(272,284): print(i+1, repr(lines[i])[:85])
print("---")
for i in range(336,344): print(i+1, repr(lines[i])[:85])
