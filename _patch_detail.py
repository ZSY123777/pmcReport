from pathlib import Path
p = Path('pva-service/src/main/java/com/pva/proddemand/PpExportXmlFill.java')
t = p.read_text(encoding='utf-8')
old = '        int firstWeekCol = weekCols.isEmpty() ? PpFixedPeriodLayout.FIRST_WEEK_COL_NO : weekCols.get(0);\n        writeStoredWeekDates(xml, firstWeekCol, version, dateXf);'
new = '        int firstWeekCol = PpFixedPeriodLayout.FIRST_WEEK_COL_NO;\n        writeStoredWeekDates(xml, firstWeekCol, version, dateXf);'
c = t.count(old)
print('detail_blocks', c)
if c >= 1:
    t = t.replace(old, new)  # all remaining (detail)
    p.write_text(t, encoding='utf-8')
    print('detail_forced')
# verify formula + helpers compile-ish
for f in [
    'pva-service/src/main/java/com/pva/proddemand/PpDetailPeriodFormulas.java',
    'pva-service/src/main/java/com/pva/proddemand/PpExportXmlFill.java',
]:
    text = Path(f).read_text(encoding='utf-8')
    print(f, 'P:$BK' in text, 'addHeaderDateXf' in text or 'IFERROR' in text)
# show findHeaderDateXf contains line
i = t.find('tag.contains')
print(repr(t[i:i+120]))
# show addHeaderDateXf xf line
i = t.find('private static String addHeaderDateXf')
print(t[i:i+450])
