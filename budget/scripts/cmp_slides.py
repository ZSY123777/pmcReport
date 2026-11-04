import re
import zipfile
from collections import Counter

z = zipfile.ZipFile(r"D:\new\pmcReport\budget\dist-verify\user-plain.bin")
for n in (1, 2, 4, 5, 6):
    s = z.read(f"ppt/slides/slide{n}.xml").decode("utf-8")
    prst = Counter(re.findall(r'prst="([^"]+)"', s))
    print("slide", n, "charts", s.count("graphicFrame"), "prst", dict(prst))
    print("  rectRadius-ish adj", s.count('name="adj"'))
    print("  transparency alpha", s.count("<a:alpha"))
