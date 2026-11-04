import re
import zipfile

z = zipfile.ZipFile(r"D:\new\pmcReport\budget\dist-verify\user-plain.bin")
s = z.read("ppt/slides/slide4.xml").decode("utf-8")
# find suspicious
for pat in ["ROUNDED", "val=\"\"", "cx=\"0\"", "cy=\"0\"", "NaN", "Infinity", "undefined"]:
    print(pat, s.count(pat))
# first graphic frame snippet lengths
frames = re.findall(r"<p:graphicFrame>.*?</p:graphicFrame>", s)
print("frames", len(frames), [len(f) for f in frames])
# off/ext with negative or zero
bads = re.findall(r'<(?:a:off|a:ext)[^>]*/>', s)
zero = [b for b in bads if '="0"' in b or '="-' in b]
print("zero/neg xfrm", len(zero))
print("\n".join(zero[:12]))
