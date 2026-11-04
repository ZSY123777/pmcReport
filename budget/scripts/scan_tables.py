import re
import zipfile

z = zipfile.ZipFile(r"D:\new\pmcReport\budget\dist-verify\user-plain.bin")
for n in (4, 5, 2):
    s = z.read(f"ppt/slides/slide{n}.xml").decode("utf-8")
    print("==", n)
    for m in re.finditer(r'<a:ext cx="(\d+)" cy="(\d+)"/></a:xfrm>.*?<a:tbl>', s):
        start = m.start()
        chunk = s[m.end() : m.end() + 8000]
        cols = [int(x) for x in re.findall(r'<a:gridCol w="(\d+)"', chunk)[:20]]
        # stop at next graphic
        cut = chunk.find("</a:tbl>")
        cols = [int(x) for x in re.findall(r'<a:gridCol w="(\d+)"', chunk[:cut])]
        cx = int(m.group(1))
        print(" cx", cx, "sum", sum(cols), "delta", sum(cols) - cx, "rows", chunk[:cut].count("<a:tr"))
