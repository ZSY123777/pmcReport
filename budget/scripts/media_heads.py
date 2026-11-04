import zipfile
z = zipfile.ZipFile(r"D:\new\pmcReport\budget\dist-verify\user-plain.bin")
for n in z.namelist():
    if "media/" in n or n.endswith(".png"):
        data = z.read(n)
        print(n, len(data), data[:8])
