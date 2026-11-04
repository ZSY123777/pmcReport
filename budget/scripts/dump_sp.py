import re
import zipfile

xml = zipfile.ZipFile(r"D:\new\pmcReport\budget\dist-verify\only-slide4.pptx").read("ppt/slides/slide4.xml").decode("utf-8")
parts = re.split(r"(<p:sp>.*?</p:sp>|<p:graphicFrame>.*?</p:graphicFrame>)", xml)
sps = [p for p in parts if p.startswith("<p:sp>")]
for i in (4, 5, 6):
    print("\n===== ", i)
    print(sps[i])
