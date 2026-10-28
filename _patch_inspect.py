from pathlib import Path
p = Path('pva-service/src/main/java/com/pva/proddemand/PpDetailPeriodFormulas.java')
text = p.read_text(encoding='utf-8')
lines = text.splitlines()
for i in range(129, 140):
    print(i + 1, repr(lines[i]))
print('has_BK', '$P:$BK' in text)
print('has_sheet', '\u826f\u7387' in text)
