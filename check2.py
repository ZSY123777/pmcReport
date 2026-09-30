import re, glob
for f in sorted(glob.glob('_pptx_check/ppt/slides/slide*.xml')):
    x = open(f, encoding='utf-8').read()
    for m in re.finditer(r'<a:prstGeom prst="roundRect">.*?</a:prstGeom>', x, re.S):
        print(f, m.group(0))
        break
