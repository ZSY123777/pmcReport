from pathlib import Path

# --- PpDetailPeriodFormulas: drop week MATCH ---
p = Path('pva-service/src/main/java/com/pva/proddemand/PpDetailPeriodFormulas.java')
text = p.read_text(encoding='utf-8')
old = '''        String yieldVal = "OFFSET(INDEX(" + YIELD_SHEET + "!$P:$BK,MATCH($B" + excelRow1
                + "," + YIELD_SHEET + "!$A:$A,0),MATCH(" + destCol + "$" + WEEK_HEADER_ROW
                + "," + YIELD_SHEET + "!$P$3:$BK$3,0)),0," + kRef + ")";
        return input + "*" + yieldVal;'''
new = '''        // Same PeriodColNo column on 良率 (no week MATCH → no #N/A past BK).
        String yieldVal = "IFERROR(OFFSET(INDEX(" + YIELD_SHEET + "!$" + destCol + ":$" + destCol
                + ",MATCH($B" + excelRow1 + "," + YIELD_SHEET + "!$A:$A,0)),0," + kRef + "),0)";
        return input + "*" + yieldVal;'''
if old not in text:
    raise SystemExit('formula block not found')
text = text.replace(old, new, 1)
# WEEK_HEADER_ROW may become unused — keep constant, javac won't fail on unused private static in some setups but might warn; if unused, remove it.
if 'WEEK_HEADER_ROW' in text and text.count('WEEK_HEADER_ROW') == 1:
    text = text.replace('    private static final int WEEK_HEADER_ROW = 3;\n', '')
p.write_text(text, encoding='utf-8')
print('formula_patched')

# --- PpExportXmlFill: header-styled date xf + yield week start align ---
p2 = Path('pva-service/src/main/java/com/pva/proddemand/PpExportXmlFill.java')
t2 = p2.read_text(encoding='utf-8')

old_ensure = '''    /** 在 styles.xml 加两个日期 xf：[0]=yyyy/m/d（今年），[1]=m/d（明年）。已存在则复用。 */
    private static int[] ensureDateStyles(Map<String, byte[]> zip) {
        String path = "xl/styles.xml";
        byte[] sb = zip.get(path);
        if (sb == null) {
            return new int[] {-1, -1};
        }
        String st = new String(sb, StandardCharsets.UTF_8);
        int fullFmtId = findNumFmtId(st, "yyyy/m/d");
        int shortFmtId = findNumFmtId(st, "m/d");
        int fullXf = findXfByNumFmt(st, fullFmtId);
        int shortXf = findXfByNumFmt(st, shortFmtId);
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
        int base = countXf(st);
        if (fullXf < 0) {
            st = addXf(st, fullFmtId);
            fullXf = base++;
            changed = true;
        }
        if (shortXf < 0) {
            st = addXf(st, shortFmtId);
            shortXf = base;
            changed = true;
        }
        if (changed) {
            zip.put(path, st.getBytes(StandardCharsets.UTF_8));
        }
        return new int[] {fullXf, shortXf};
    }'''

new_ensure = '''    /** 在 styles.xml 加两个日期 xf：[0]=yyyy/m/d（今年），[1]=m/d（明年）；复用/克隆表头蓝底字体。 */
    private static int[] ensureDateStyles(Map<String, byte[]> zip) {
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
    }'''

if old_ensure not in t2:
    raise SystemExit('ensureDateStyles block not found')
t2 = t2.replace(old_ensure, new_ensure, 1)

old_add = '''    private static String addXf(String st, int numFmtId) {
        String xf = "<xf numFmtId=\"" + numFmtId + "\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\""
                + " applyNumberFormat=\"1\"/>";
        st = st.replace("</cellXfs>", xf + "</cellXfs>");
        return st.replaceFirst("(<cellXfs count=\")\\d+(\")", "$1" + (countXf(st)) + "$2");
    }'''

new_add = '''    private static String addXf(String st, int numFmtId) {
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
        String cellXfs = st.contains("<cellXfs") ? st.substring(st.indexOf("<cellXfs")) : st;
        Matcher m = Pattern.compile("<xf [^>]*numFmtId=\"" + numFmtId + "\"[^>]*fillId=\"21\"").matcher(cellXfs);
        int idx = -1;
        int from = 0;
        while (true) {
            Matcher any = Pattern.compile("<xf ").matcher(cellXfs);
            if (!any.find(from)) {
                break;
            }
            int start = any.start();
            int end = cellXfs.indexOf(">", start);
            if (end < 0) {
                break;
            }
            String tag = cellXfs.substring(start, end + 1);
            idx++;
            if (tag.contains("numFmtId=\"" + numFmtId + "\"") && tag.contains("fillId=\"21\"")) {
                return idx;
            }
            from = start + 4;
        }
        return -1;
    }'''

if old_add not in t2:
    raise SystemExit('addXf block not found')
t2 = t2.replace(old_add, new_add, 1)

# Align yield week header write with PeriodColNo / detail (FIRST_WEEK_COL_NO).
old_yield_first = '''        int firstWeekCol = weekCols.isEmpty() ? PpFixedPeriodLayout.FIRST_PERIOD_COL_NO : weekCols.get(0);
        writeStoredWeekDates(xml, firstWeekCol, version, dateXf);'''
new_yield_first = '''        // PeriodColNo 与明细周列对齐（FIRST_WEEK_COL_NO），表头也从同列起写。
        int firstWeekCol = PpFixedPeriodLayout.FIRST_WEEK_COL_NO;
        writeStoredWeekDates(xml, firstWeekCol, version, dateXf);'''
# only replace the yield one — detail also has similar line with FIRST_WEEK_COL_NO already
count = t2.count(old_yield_first)
if count != 1:
    # try replace only in patchYield context - count occurrences of FIRST_PERIOD_COL_NO fallback
    print('yield_first count', count)
    if count == 0:
        raise SystemExit('yield firstWeekCol block not found')
t2 = t2.replace(old_yield_first, new_yield_first, 1)

p2.write_text(t2, encoding='utf-8')
print('styles_and_yield_start_patched')
