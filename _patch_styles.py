from pathlib import Path
import re

p2 = Path('pva-service/src/main/java/com/pva/proddemand/PpExportXmlFill.java')
t2 = p2.read_text(encoding='utf-8')

# Replace ensureDateStyles body: use findHeaderDateXf + addHeaderDateXf
t2_new, n1 = re.subn(
    r'(private static int\[\] ensureDateStyles\(Map<String, byte\[\]> zip\) \{.*?\n'
    r'        int fullFmtId = findNumFmtId\(st, "yyyy/m/d"\);\n'
    r'        int shortFmtId = findNumFmtId\(st, "m/d"\);\n'
    r'        int fullXf = findXfByNumFmt\(st, fullFmtId\);\n'
    r'        int shortXf = findXfByNumFmt\(st, shortFmtId\);\n'
    r'        boolean changed = false;\n'
    r'        if \(fullFmtId < 0\) \{\n'
    r'            fullFmtId = nextNumFmtId\(st\);\n'
    r'            st = addNumFmt\(st, fullFmtId, "yyyy/m/d;@"\);\n'
    r'            changed = true;\n'
    r'        \}\n'
    r'        if \(shortFmtId < 0\) \{\n'
    r'            shortFmtId = nextNumFmtId\(st\);\n'
    r'            st = addNumFmt\(st, shortFmtId, "m/d;@"\);\n'
    r'            changed = true;\n'
    r'        \}\n'
    r'        int base = countXf\(st\);\n'
    r'        if \(fullXf < 0\) \{\n'
    r'            st = addXf\(st, fullFmtId\);\n'
    r'            fullXf = base\+\+;\n'
    r'            changed = true;\n'
    r'        \}\n'
    r'        if \(shortXf < 0\) \{\n'
    r'            st = addXf\(st, shortFmtId\);\n'
    r'            shortXf = base;\n'
    r'            changed = true;\n'
    r'        \}\n'
    r'        if \(changed\) \{\n'
    r'            zip\.put\(path, st\.getBytes\(StandardCharsets\.UTF_8\)\);\n'
    r'        \}\n'
    r'        return new int\[\] \{fullXf, shortXf\};\n'
    r'    \})',
    '''private static int[] ensureDateStyles(Map<String, byte[]> zip) {
        String path = "xl/styles.xml";
        byte[] sb = zip.get(path);
        if (sb == null) {
            return new int[] {-1, -1};
        }
        String st = new String(sb, StandardCharsets.UTF_8);
        int fullFmtId = findNumFmtId(st, "yyyy/m/d");
        int shortFmtId = findNumFmtId(st, "m/d");
        boolean changed = false;
        if (fullFmtId < 0) {
            fullFmtId = nextNumFmtId(st);
            st = addNumFmt(st, fullFmtId, "yyyy/m/d;@");
            changed = true;
        }
        if (shortFmtId < 0) {
            shortFmtId = nextNumFmtId(st);
            st = addNumFmt(st, shortFmtId, "m/d;@");
            changed = true;
        }
        int fullXf = findHeaderDateXf(st, fullFmtId);
        int shortXf = findHeaderDateXf(st, shortFmtId);
        int base = countXf(st);
        if (fullXf < 0) {
            st = addHeaderDateXf(st, fullFmtId);
            fullXf = base++;
            changed = true;
        }
        if (shortXf < 0) {
            st = addHeaderDateXf(st, shortFmtId);
            shortXf = base;
            changed = true;
        }
        if (changed) {
            zip.put(path, st.getBytes(StandardCharsets.UTF_8));
        }
        return new int[] {fullXf, shortXf};
    }''',
    t2,
    count=1,
    flags=re.S,
)
print('ensure_replaced', n1)
t2 = t2_new

# Replace addXf method with header-styled helpers
pat_add = re.compile(
    r'    private static String addXf\(String st, int numFmtId\) \{\n'
    r'        String xf = "<xf numFmtId=\\"\" \+ numFmtId \+ \\"\" fontId=\\"0\\" fillId=\\"0\\" borderId=\\"0\\" xfId=\\"0\\""\n'
    r'                \+ " applyNumberFormat=\\"1\\"/>";\n'
    r'        st = st\.replace\("</cellXfs>", xf \+ "</cellXfs>"\);\n'
    r'        return st\.replaceFirst\("\(<cellXfs count=\\"\)\\\\d\+\(\\""\), "\$1" \+ \(countXf\(st\)\) \+ "\$2"\);\n'
    r'    \}\n',
)
# Simpler: find line numbers and splice
lines = t2.splitlines(keepends=True)
start = end = None
for i, line in enumerate(lines):
    if line.startswith('    private static String addXf(String st, int numFmtId)'):
        start = i
    if start is not None and end is None and i > start and line.startswith('    private static') and 'addXf' not in line:
        end = i
        break
    if start is not None and end is None and i > start and line.startswith('    /**') and '周' in line:
        end = i
        break
print('addXf lines', start, end)
if start is None:
    raise SystemExit('addXf start missing')
# find closing brace of addXf only
brace = 0
end = None
for i in range(start, len(lines)):
    brace += lines[i].count('{') - lines[i].count('}')
    if i > start and brace == 0:
        end = i + 1
        break
print('addXf end', end)
helper = '''    private static String addXf(String st, int numFmtId) {
        return addHeaderDateXf(st, numFmtId);
    }

    /** 与模板表头 E~O（xf≈251）一致：fontId=2、蓝底 fillId=21、边框。 */
    private static String addHeaderDateXf(String st, int numFmtId) {
        String xf = "<xf numFmtId=\\"" + numFmtId + "\\" fontId=\\"2\\" fillId=\\"21\\" borderId=\\"1\\" xfId=\\"1\\""
                + " applyNumberFormat=\\"1\\" applyFont=\\"1\\" applyFill=\\"1\\" applyBorder=\\"1\\" applyAlignment=\\"1\\">"
                + "<alignment horizontal=\\"left\\" vertical=\\"center\\"/></xf>";
        st = st.replace("</cellXfs>", xf + "</cellXfs>");
        return st.replaceFirst("(<cellXfs count=\\")\\\\d+(\\")", "$1" + (countXf(st)) + "$2");
    }

    /** 只要带表头蓝底的日期 xf，避免复用到无底样式。 */
    private static int findHeaderDateXf(String st, int numFmtId) {
        if (numFmtId < 0) {
            return -1;
        }
        int from = st.indexOf("<cellXfs");
        int to = st.indexOf("</cellXfs>");
        String cellXfs = (from >= 0 && to > from) ? st.substring(from, to) : st;
        int idx = -1;
        int pos = 0;
        while (true) {
            int startXf = cellXfs.indexOf("<xf ", pos);
            if (startXf < 0) {
                break;
            }
            int endXf = cellXfs.indexOf(">", startXf);
            if (endXf < 0) {
                break;
            }
            String tag = cellXfs.substring(startXf, endXf + 1);
            idx++;
            if (tag.contains("numFmtId=\\"" + numFmtId + "\\"") && tag.contains("fillId=\\"21\\"")) {
                return idx;
            }
            pos = startXf + 4;
        }
        return -1;
    }

'''
# Fix the helper string - I over-escaped. Build with normal Java source:
helper = (
    '    private static String addXf(String st, int numFmtId) {\n'
    '        return addHeaderDateXf(st, numFmtId);\n'
    '    }\n'
    '\n'
    '    /** 与模板表头 E~O（xf≈251）一致：fontId=2、蓝底 fillId=21、边框。 */\n'
    '    private static String addHeaderDateXf(String st, int numFmtId) {\n'
    '        String xf = "<xf numFmtId=\\"" + numFmtId + "\\" fontId=\\"2\\" fillId=\\"21\\" borderId=\\"1\\" xfId=\\"1\\""\n'
    '                + " applyNumberFormat=\\"1\\" applyFont=\\"1\\" applyFill=\\"1\\" applyBorder=\\"1\\" applyAlignment=\\"1\\">"\n'
    '                + "<alignment horizontal=\\"left\\" vertical=\\"center\\"/></xf>";\n'
    '        st = st.replace("</cellXfs>", xf + "</cellXfs>");\n'
    '        return st.replaceFirst("(<cellXfs count=\\")\\\\d+(\\")", "$1" + (countXf(st)) + "$2");\n'
    '    }\n'
    '\n'
    '    /** 只要带表头蓝底的日期 xf，避免复用到无底样式。 */\n'
    '    private static int findHeaderDateXf(String st, int numFmtId) {\n'
    '        if (numFmtId < 0) {\n'
    '            return -1;\n'
    '        }\n'
    '        int from = st.indexOf("<cellXfs");\n'
    '        int to = st.indexOf("</cellXfs>");\n'
    '        String cellXfs = (from >= 0 && to > from) ? st.substring(from, to) : st;\n'
    '        int idx = -1;\n'
    '        int pos = 0;\n'
    '        while (true) {\n'
    '            int startXf = cellXfs.indexOf("<xf ", pos);\n'
    '            if (startXf < 0) {\n'
    '                break;\n'
    '            }\n'
    '            int endXf = cellXfs.indexOf(">", startXf);\n'
    '            if (endXf < 0) {\n'
    '                break;\n'
    '            }\n'
    '            String tag = cellXfs.substring(startXf, endXf + 1);\n'
    '            idx++;\n'
    '            if (tag.contains("numFmtId=\\"" + numFmtId + "\\"") && tag.contains("fillId=\\"21\\"")) {\n'
    '                return idx;\n'
    '            }\n'
    '            pos = startXf + 4;\n'
    '        }\n'
    '        return -1;\n'
    '    }\n'
    '\n'
)
# The above still wrong for contains - in Java source we need: tag.contains("numFmtId=\"" + numFmtId + "\"")
# Writing file via bytes carefully
helper = r'''    private static String addXf(String st, int numFmtId) {
        return addHeaderDateXf(st, numFmtId);
    }

    /** 与模板表头 E~O（xf≈251）一致：fontId=2、蓝底 fillId=21、边框。 */
    private static String addHeaderDateXf(String st, int numFmtId) {
        String xf = "<xf numFmtId=\"" + numFmtId + "\" fontId=\"2\" fillId=\"21\" borderId=\"1\" xfId=\"1\""
                + " applyNumberFormat=\"1\" applyFont=\"1\" applyFill=\"1\" applyBorder=\"1\" applyAlignment=\"1\">"
                + "<alignment horizontal=\"left\" vertical=\"center\"/></xf>";
        st = st.replace("</cellXfs>", xf + "</cellXfs>");
        return st.replaceFirst("(<cellXfs count=\")\\d+(\")", "$1" + (countXf(st)) + "$2");
    }

    /** 只要带表头蓝底的日期 xf，避免复用到无底样式。 */
    private static int findHeaderDateXf(String st, int numFmtId) {
        if (numFmtId < 0) {
            return -1;
        }
        int from = st.indexOf("<cellXfs");
        int to = st.indexOf("</cellXfs>");
        String cellXfs = (from >= 0 && to > from) ? st.substring(from, to) : st;
        int idx = -1;
        int pos = 0;
        while (true) {
            int startXf = cellXfs.indexOf("<xf ", pos);
            if (startXf < 0) {
                break;
            }
            int endXf = cellXfs.indexOf(">", startXf);
            if (endXf < 0) {
                break;
            }
            String tag = cellXfs.substring(startXf, endXf + 1);
            idx++;
            if (tag.contains("numFmtId=\"" + numFmtId + "\"") && tag.contains("fillId=\"21\"")) {
                return idx;
            }
            pos = startXf + 4;
        }
        return -1;
    }

'''
lines[start:end] = [helper]
t2 = ''.join(lines)

# Align yield week header write start
old = '        int firstWeekCol = weekCols.isEmpty() ? PpFixedPeriodLayout.FIRST_PERIOD_COL_NO : weekCols.get(0);\n        writeStoredWeekDates(xml, firstWeekCol, version, dateXf);'
new = '        // PeriodColNo 与明细周列对齐，表头从 FIRST_WEEK_COL_NO 起写。\n        int firstWeekCol = PpFixedPeriodLayout.FIRST_WEEK_COL_NO;\n        writeStoredWeekDates(xml, firstWeekCol, version, dateXf);'
if old not in t2:
    raise SystemExit('yield firstWeekCol not found, count PERIOD=' + str(t2.count('FIRST_PERIOD_COL_NO')))
t2 = t2.replace(old, new, 1)

# Update comment on writeStoredWeekDates about MATCH
t2 = t2.replace('单元格真值始终带年，供 MATCH。', '单元格真值始终带年；Plan Output 按同列取良率。')

p2.write_text(t2, encoding='utf-8')
print('ok')
# verify
print('findHeaderDateXf' in t2, 'addHeaderDateXf' in t2, 'FIRST_PERIOD_COL_NO' in t2)
print('yield start snippet:')
i = t2.find('PeriodColNo 与明细')
print(t2[i:i+180] if i>=0 else 'missing')
