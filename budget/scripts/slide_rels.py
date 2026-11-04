import zipfile
z = zipfile.ZipFile(r"D:\new\pmcReport\budget\dist-verify\user-plain.bin")
for n in (1, 4, 5):
    print("---- rels", n)
    print(z.read(f"ppt/slides/_rels/slide{n}.xml.rels").decode("utf-8")[:1500])
