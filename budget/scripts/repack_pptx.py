import zipfile
from pathlib import Path

src = Path(r"D:\new\pmcReport\budget\dist-verify\user-plain.bin")
dst = Path(r"D:\new\pmcReport\budget\dist-verify\open-repack.pptx")
with zipfile.ZipFile(src, "r") as zin, zipfile.ZipFile(dst, "w", compression=zipfile.ZIP_DEFLATED) as zout:
    for info in zin.infolist():
        data = zin.read(info.filename)
        if info.filename == "ppt/slides/slide1.xml":
            data = data.replace(b'fmla="val 21600000"', b'fmla="val 21599999"')
        zout.writestr(info.filename, data)
print("repack", dst.stat().st_size)
