import io
p=r"pva-service/src/main/java/com/pva/proddemand/PpExportZipPost.java"
lines=io.open(p,encoding="utf-8",errors="replace").read().split("\n")
print("total", len(lines))
for i in range(273,282):
    print(i+1, repr(lines[i]))
print("---")
for i in range(338,345):
    print(i+1, repr(lines[i]))
