import re, glob
for f in sorted(glob.glob('_pptx_check/ppt/slides/slide*.xml')):
    x = open(f, encoding='utf-8').read()
    geoms = re.findall(r'prstGeom prst="([^"]+)"', x)
    print(f, set(geoms))
