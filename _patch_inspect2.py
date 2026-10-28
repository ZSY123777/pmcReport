from pathlib import Path
p = Path('pva-service/src/main/java/com/pva/proddemand/PpExportXmlFill.java')
text = p.read_text(encoding='utf-8')
# locate ensureDateStyles / addXf
for key in ['ensureDateStyles', 'addXf(', 'findXfByNumFmt', 'FIRST_PERIOD_COL_NO', 'writeStoredWeekDates']:
    print(key, text.find(key))
idx = text.find('private static String addXf')
print('--- addXf ---')
print(repr(text[idx:idx+350]))
idx2 = text.find('ensureDateStyles')
# find method start
i = text.rfind('/**', 0, text.find('private static int[] ensureDateStyles'))
print('--- ensure header ---')
print(repr(text[i:i+120]))
print('--- ensure body start ---')
j = text.find('private static int[] ensureDateStyles')
print(repr(text[j:j+800]))
