import zipfile, re, glob
c=sorted(glob.glob(r"C:\Users\eva.zhan\Downloads\*.xlsx"), key=lambda s: -__import__('os').path.getmtime(s))
p=c[0]
print(p)
z=zipfile.ZipFile(p)
wb=z.read('xl/workbook.xml').decode('utf8')
print(re.findall(r'<sheet[^>]*name="([^"]*)"', wb))
