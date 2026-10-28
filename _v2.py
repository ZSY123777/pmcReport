from pathlib import Path
t = Path('pva-service/src/main/java/com/pva/proddemand/PpExportXmlFill.java').read_text(encoding='utf-8')
i = t.find('private static int findHeaderDateXf')
print('def at', i)
print(t[i:i+1100] if i>=0 else 'MISSING DEF')
i2 = t.find('private static String addHeaderDateXf')
print('==== addHeader ====')
print(t[i2:i2+700] if i2>=0 else 'MISSING')
