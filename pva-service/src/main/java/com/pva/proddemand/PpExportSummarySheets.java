package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 全量导出：总结周列裁剪 + 投产汇总-周透视列随 {@link PpSummaryReportWindow} 刷新。 */
final class PpExportSummarySheets {

    private static final int SUMMARY_HEADER_ROW_1 = 3;
    private static final Pattern CACHE_FIELD = Pattern.compile("<cacheField name=\"([^\"]+)\"");
    private static final Pattern DATA_FIELD = Pattern.compile("<dataField name=\"([^\"]+)\" fld=\"(\\d+)\"");
    private static final Pattern DATA_FIELDS_BLOCK = Pattern.compile("<dataFields count=\"\\d+\">(.*?)</dataFields>",
            Pattern.DOTALL);
    private static final Pattern COL_ITEMS_BLOCK = Pattern.compile("<colItems count=\"\\d+\">(.*?)</colItems>",
            Pattern.DOTALL);
    private static final Pattern LOCATION_REF = Pattern.compile(
            "(<location ref=\")([A-Z]+)(\\d+):([A-Z]+)(\\d+)(\"[^>]*>)");
    private static final Pattern LOCATION_FIRST_DATA_COL = Pattern.compile(
            "<location ref=\"[^\"]+\"[^>]*firstDataCol=\"(\\d+)\"");
    private static final Pattern ISO_DATETIME_HEADER = Pattern.compile("^20\\d{2}-\\d{2}-\\d{2}");
    private static final Pattern FORMULA_HEADER = Pattern.compile("^=.+");
    private static final DateTimeFormatter WEEK_HEADER = DateTimeFormatter.ofPattern("yyyy/M/d");

    private PpExportSummarySheets() {
    }

    /**
     * 总结周列表头写成与投产明细一致的 {@code yyyy/M/d}（如 2026/10/15），避免仅 M/D 导致 SUMIFS 对不齐明细列。
     */
    static void syncWeekHeadersFromDetail(Sheet summary, Sheet detail, int summaryHeaderRow1, int detailHeaderRow1) {
        if (summary == null || detail == null) {
            return;
        }
        Row sumHeader = summary.getRow(summaryHeaderRow1 - 1);
        if (sumHeader == null) {
            return;
        }
        Map<LocalDate, Integer> detailWeeks = PpSummaryFormulas.detailWeekColumnMap(detail, detailHeaderRow1);
        if (detailWeeks.isEmpty()) {
            return;
        }
        int headerYear = PpSummaryReportWindow.end().getYear();
        short last = sumHeader.getLastCellNum();
        LocalDate prev = null;
        for (int c = 0; c < last; c++) {
            Cell cell = sumHeader.getCell(c);
            if (cell == null || isSummaryAuxDuplicateHeader(cell)) {
                continue;
            }
            LocalDate guess = weekHeaderDate(cell, headerYear, c, summary, summaryHeaderRow1);
            if (guess == null) {
                continue;
            }
            LocalDate sequenced = sequenceWeekHeader(prev, guess);
            cell.setCellValue(WEEK_HEADER.format(sequenced));
            prev = sequenced;
        }
    }

    /**
     * 从左到右排周列。跨年时 12 月后面的 1 月是下一年；标签乱序（1/15、1/8、1/1）时改成上一列的下一周。
     */
    static LocalDate sequenceWeekHeader(LocalDate prev, LocalDate parsed) {
        if (parsed == null) {
            return prev;
        }
        if (prev == null) {
            return parsed;
        }
        LocalDate candidate = parsed;
        if (!candidate.isAfter(prev)) {
            int year = prev.getYear();
            int month = parsed.getMonthValue();
            int day = Math.min(parsed.getDayOfMonth(), java.time.YearMonth.of(year, month).lengthOfMonth());
            candidate = LocalDate.of(year, month, day);
            while (!candidate.isAfter(prev)) {
                year++;
                day = Math.min(parsed.getDayOfMonth(), java.time.YearMonth.of(year, month).lengthOfMonth());
                candidate = LocalDate.of(year, month, day);
            }
        }
        if (candidate.isAfter(prev.plusDays(14))) {
            return nextPlanWeek(prev);
        }
        return candidate;
    }

    static LocalDate nextPlanWeek(LocalDate date) {
        int day = date.getDayOfMonth();
        if (day < 8) {
            return date.withDayOfMonth(8);
        }
        if (day < 15) {
            return date.withDayOfMonth(15);
        }
        if (day < 22) {
            return date.withDayOfMonth(22);
        }
        return date.plusMonths(1).withDayOfMonth(1);
    }

    static void applyZip(Map<String, byte[]> zip) {
        if (zip == null || zip.isEmpty()) {
            return;
        }
        String pivotPath = "xl/pivotTables/pivotTable2.xml";
        patchPivotWeekFields(zip, pivotPath, "xl/pivotCache/pivotCacheDefinition4.xml");
        trimPivotSheetTrailingCells(zip, pivotPath);
    }

    static void applySummarySheet(Sheet summary) {
        if (summary == null) {
            return;
        }
        trimWeekColumns(summary, SUMMARY_HEADER_ROW_1);
    }

    private static void trimWeekColumns(Sheet sheet, int headerRow1) {
        Row header = sheet.getRow(headerRow1 - 1);
        if (header == null) {
            return;
        }
        int headerYear = PpSummaryReportWindow.end().getYear();
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            Cell cell = header.getCell(c);
            if (isSummaryAuxDuplicateHeader(cell)) {
                sheet.setColumnHidden(c, true);
                clearSummaryColumnData(sheet, headerRow1, c);
                continue;
            }
            LocalDate d = weekHeaderDate(cell, headerYear, c, sheet, headerRow1);
            if (d == null) {
                continue;
            }
            if (PpSummaryReportWindow.contains(d)) {
                sheet.setColumnHidden(c, false);
            } else {
                sheet.setColumnHidden(c, true);
            }
        }
    }

    /**
     * 模版右侧第二套周表头：带年份的文本、公式列，以及 Excel 日期序列（显示成 2026/9/1）。
     * 左侧正列是「9/1」文本，不能当成重复列。
     */
    private static boolean isSummaryAuxDuplicateHeader(Cell cell) {
        if (cell == null) {
            return false;
        }
        if (isSummaryJunkHeaderText(com.pva.excel.CellValues.rawCellText(cell))) {
            return true;
        }
        org.apache.poi.ss.usermodel.CellType type = cell.getCellType();
        if (type == org.apache.poi.ss.usermodel.CellType.FORMULA) {
            return true;
        }
        if (type == org.apache.poi.ss.usermodel.CellType.NUMERIC) {
            double v = cell.getNumericCellValue();
            return v >= 20000 && v <= 80000;
        }
        return false;
    }

    /** 总结表头：重复/脏列（右侧 ISO 日期、公式列等），不写 SUMIFS、导出隐藏。 */
    static boolean isSummaryJunkHeaderText(String raw) {
        if (raw == null) {
            return false;
        }
        String t = raw.trim();
        if (t.isEmpty()) {
            return false;
        }
        return ISO_DATETIME_HEADER.matcher(t).find()
                || FORMULA_HEADER.matcher(t).find();
    }

    private static void clearSummaryColumnData(Sheet sheet, int headerRow1, int col0) {
        int last = sheet.getLastRowNum();
        for (int r = headerRow1; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            Cell cell = row.getCell(col0);
            if (cell != null) {
                cell.setBlank();
            }
        }
    }

    private static LocalDate weekHeaderDate(Cell cell, int headerYear, int col0, Sheet sheet, int headerRow1) {
        LocalDate direct = PpExportSheetStyles.dateAt(cell);
        if (direct != null) {
            return direct;
        }
        String raw = cell == null ? "" : com.pva.excel.CellValues.rawCellText(cell).trim();
        if (raw.isEmpty()) {
            return null;
        }
        LocalDate parsed = PpSummaryFormulas.parseLooseDate(raw, null);
        if (parsed != null && raw.matches("(?i)^20\\d{2}/.*")) {
            return parsed;
        }
        int year = inferHeaderYear(sheet, headerRow1, col0, headerYear);
        return PpSummaryFormulas.parseLooseDate(raw, year);
    }

    private static int inferHeaderYear(Sheet sheet, int headerRow1, int col0, int defaultYear) {
        Row header = sheet.getRow(headerRow1 - 1);
        if (header == null) {
            return defaultYear;
        }
        for (int c = col0; c >= 0; c--) {
            Cell cell = header.getCell(c);
            LocalDate d = PpExportSheetStyles.dateAt(cell);
            if (d != null) {
                return d.getYear();
            }
            String raw = cell == null ? "" : com.pva.excel.CellValues.rawCellText(cell).trim();
            LocalDate parsed = PpSummaryFormulas.parseLooseDate(raw, null);
            if (parsed != null && raw.matches("(?i)^20\\d{2}/.*")) {
                return parsed.getYear();
            }
        }
        return defaultYear;
    }

    /**
     * 模版在透视区右侧（N 列及以后）留了空占位格，导出扩周列后 Excel 仍会画出无数据的蓝表头；按 location 裁掉。
     */
    private static void trimPivotSheetTrailingCells(Map<String, byte[]> zip, String pivotPath) {
        byte[] pivotBytes = zip.get(pivotPath);
        if (pivotBytes == null) {
            return;
        }
        String pivotXml = new String(pivotBytes, StandardCharsets.UTF_8);
        Matcher loc = LOCATION_REF.matcher(pivotXml);
        if (!loc.find()) {
            return;
        }
        int topRow = Integer.parseInt(loc.group(3));
        int bottomRow = Integer.parseInt(loc.group(5));
        int endCol1 = PpExportWeekOutline.colIndex(loc.group(4));
        if (endCol1 < 1 || bottomRow < topRow) {
            return;
        }
        String sheetPath = worksheetPathForPivot(zip, pivotPath);
        if (sheetPath == null) {
            return;
        }
        byte[] sheetBytes = zip.get(sheetPath);
        if (sheetBytes == null) {
            return;
        }
        String trimmed = stripWorksheetCellsRightOf(new String(sheetBytes, StandardCharsets.UTF_8),
                topRow, bottomRow, endCol1);
        if (!trimmed.equals(new String(sheetBytes, StandardCharsets.UTF_8))) {
            zip.put(sheetPath, trimmed.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static String worksheetPathForPivot(Map<String, byte[]> zip, String pivotPath) {
        String file = pivotPath.substring(pivotPath.lastIndexOf('/') + 1);
        for (String relKey : zip.keySet()) {
            if (!relKey.startsWith("xl/worksheets/_rels/sheet") || !relKey.endsWith(".xml.rels")) {
                continue;
            }
            String rels = new String(zip.get(relKey), StandardCharsets.UTF_8);
            if (!rels.contains(file)) {
                continue;
            }
            return relKey.replace("/_rels/", "/").replace(".rels", "");
        }
        return null;
    }

    private static final Pattern WORKSHEET_ROW = Pattern.compile(
            "<row\\b([^>]*\\br=\"(\\d+)\"[^>]*)>(.*?)</row>", Pattern.DOTALL);
    private static final Pattern WORKSHEET_CELL = Pattern.compile(
            "<c\\b[^>]*\\br=\"([A-Z]+)(\\d+)\"(?:\\s*/>|>.*?</c>)", Pattern.DOTALL);

    private static String stripWorksheetCellsRightOf(String sheetXml, int topRow, int bottomRow, int endCol1) {
        Matcher rows = WORKSHEET_ROW.matcher(sheetXml);
        StringBuffer out = new StringBuffer(sheetXml.length());
        while (rows.find()) {
            int rowNum = Integer.parseInt(rows.group(2));
            if (rowNum < topRow || rowNum > bottomRow) {
                rows.appendReplacement(out, Matcher.quoteReplacement(rows.group(0)));
                continue;
            }
            String rowInner = rows.group(3);
            Matcher cells = WORKSHEET_CELL.matcher(rowInner);
            StringBuilder kept = new StringBuilder(rowInner.length());
            while (cells.find()) {
                if (PpExportWeekOutline.colIndex(cells.group(1)) <= endCol1) {
                    kept.append(cells.group(0));
                }
            }
            String neu = "<row" + rows.group(1) + ">" + kept + "</row>";
            rows.appendReplacement(out, Matcher.quoteReplacement(neu));
        }
        rows.appendTail(out);
        return out.toString();
    }

    private static void patchPivotWeekFields(Map<String, byte[]> zip, String pivotPath, String cachePath) {
        byte[] cacheBytes = zip.get(cachePath);
        byte[] pivotBytes = zip.get(pivotPath);
        if (cacheBytes == null || pivotBytes == null) {
            return;
        }
        String cacheXml = new String(cacheBytes, StandardCharsets.UTF_8);
        List<WeekField> weeks = parseWeekCacheFields(cacheXml);
        if (weeks.isEmpty()) {
            return;
        }
        List<WeekField> visible = new ArrayList<>();
        for (WeekField w : weeks) {
            if (PpSummaryReportWindow.contains(w.date)) {
                visible.add(w);
            }
        }
        if (visible.isEmpty()) {
            return;
        }
        String pivotXml = new String(pivotBytes, StandardCharsets.UTF_8);
        String rebuilt = rebuildDataFields(pivotXml, visible);
        rebuilt = syncPivotFieldDataFlags(rebuilt, visible);
        rebuilt = rebuildColItems(rebuilt, visible.size());
        rebuilt = resizePivotLocation(rebuilt, visible.size());
        if (!rebuilt.equals(pivotXml)) {
            zip.put(pivotPath, rebuilt.getBytes(StandardCharsets.UTF_8));
        }
    }

    private static int countDataFields(String pivotXml) {
        Matcher block = DATA_FIELDS_BLOCK.matcher(pivotXml);
        if (!block.find()) {
            return 0;
        }
        int n = 0;
        Matcher df = DATA_FIELD.matcher(block.group(1));
        while (df.find()) {
            n++;
        }
        return n;
    }

    private static List<WeekField> parseWeekCacheFields(String cacheXml) {
        List<WeekField> out = new ArrayList<>();
        Matcher m = CACHE_FIELD.matcher(cacheXml);
        int fld = 0;
        while (m.find()) {
            String rawName = m.group(1);
            String normalized = rawName.trim().replace("//", "/");
            LocalDate d = PpSummaryFormulas.parseLooseDate(normalized, null);
            if (d == null) {
                d = parseWeekLabel(normalized);
            }
            if (d != null) {
                out.add(new WeekField(fld, rawName, d));
            }
            fld++;
        }
        return out;
    }

    private static LocalDate parseWeekLabel(String name) {
        String t = name.trim().replace("  ", " ");
        Matcher ymd = Pattern.compile("^(20\\d{2})/(\\d{1,2})/(\\d{1,2})$").matcher(t);
        if (ymd.matches()) {
            return LocalDate.of(Integer.parseInt(ymd.group(1)), Integer.parseInt(ymd.group(2)),
                    Integer.parseInt(ymd.group(3)));
        }
        return null;
    }

    private static String rebuildDataFields(String pivotXml, List<WeekField> visible) {
        Matcher block = DATA_FIELDS_BLOCK.matcher(pivotXml);
        if (!block.find()) {
            return pivotXml;
        }
        StringBuilder inner = new StringBuilder();
        for (WeekField w : visible) {
            // 必须与 pivotCache 中 cacheField 完全一致（含前导空格），否则 Excel 打开会修复透视
            inner.append("<dataField name=\"").append(escapeXml(w.name))
                    .append("\" fld=\"").append(w.fld)
                    .append("\" baseField=\"0\" baseItem=\"0\"/>");
        }
        String neu = "<dataFields count=\"" + visible.size() + "\">" + inner + "</dataFields>";
        return block.replaceFirst(Matcher.quoteReplacement(neu));
    }

    /**
     * dataFields 里出现的周列，对应 pivotField 必须带 dataField="1"，多出来的要去掉。
     * 只改 dataFields、不改这个标记时，Excel 打开会修复 pivotTable2。
     */
    private static String syncPivotFieldDataFlags(String pivotXml, List<WeekField> visible) {
        Set<Integer> dataFlds = new HashSet<>();
        for (WeekField w : visible) {
            dataFlds.add(w.fld);
        }
        int startTag = pivotXml.indexOf("<pivotFields");
        if (startTag < 0) {
            return pivotXml;
        }
        int bodyStart = pivotXml.indexOf('>', startTag);
        int bodyEnd = pivotXml.indexOf("</pivotFields>", bodyStart);
        if (bodyStart < 0 || bodyEnd < 0) {
            return pivotXml;
        }
        String body = pivotXml.substring(bodyStart + 1, bodyEnd);
        Matcher pf = Pattern.compile("<pivotField\\b[^>]*>").matcher(body);
        StringBuffer sb = new StringBuffer();
        int idx = 0;
        while (pf.find()) {
            String tag = pf.group();
            boolean want = dataFlds.contains(idx);
            String neu = tag;
            if (want && !tag.contains("dataField=")) {
                neu = tag.replace("<pivotField", "<pivotField dataField=\"1\"");
            } else if (!want && tag.contains("dataField=\"")) {
                neu = tag.replaceAll("\\s*dataField=\"\\d+\"", "");
            }
            pf.appendReplacement(sb, Matcher.quoteReplacement(neu));
            idx++;
        }
        pf.appendTail(sb);
        return pivotXml.substring(0, bodyStart + 1) + sb + pivotXml.substring(bodyEnd);
    }

    private static String rebuildColItems(String pivotXml, int count) {
        if (count <= 0) {
            return pivotXml;
        }
        Matcher block = COL_ITEMS_BLOCK.matcher(pivotXml);
        if (!block.find()) {
            return pivotXml;
        }
        StringBuilder inner = new StringBuilder();
        inner.append("<i><x/></i>");
        for (int i = 1; i < count; i++) {
            inner.append("<i i=\"").append(i).append("\"><x v=\"").append(i).append("\"/></i>");
        }
        String neu = "<colItems count=\"" + count + "\">" + inner + "</colItems>";
        return block.replaceFirst(Matcher.quoteReplacement(neu));
    }

    /** 按 dataField 数量重算透视表 location 右边界（firstDataCol + 值列数）。 */
    private static String resizePivotLocation(String pivotXml, int dataFieldCount) {
        if (dataFieldCount <= 0) {
            return pivotXml;
        }
        Matcher m = LOCATION_REF.matcher(pivotXml);
        if (!m.find()) {
            return pivotXml;
        }
        int startCol1 = PpExportWeekOutline.colIndex(m.group(2));
        int firstDataCol = 0;
        Matcher fdc = LOCATION_FIRST_DATA_COL.matcher(pivotXml);
        if (fdc.find()) {
            firstDataCol = Integer.parseInt(fdc.group(1));
        }
        int endCol1 = startCol1 + firstDataCol + dataFieldCount - 1;
        if (endCol1 < startCol1) {
            return pivotXml;
        }
        String endCol = columnLetters(endCol1);
        String neu = m.group(1) + m.group(2) + m.group(3) + ":" + endCol + m.group(5) + m.group(6);
        return m.replaceFirst(Matcher.quoteReplacement(neu));
    }

    private static String columnLetters(int col1) {
        StringBuilder sb = new StringBuilder();
        int n = col1;
        while (n > 0) {
            n--;
            sb.insert(0, (char) ('A' + (n % 26)));
            n /= 26;
        }
        return sb.toString();
    }

    private static String escapeXml(String s) {
        return s.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;");
    }

    private static final class WeekField {
        final int fld;
        final String name;
        final LocalDate date;

        WeekField(int fld, String name, LocalDate date) {
            this.fld = fld;
            this.name = name;
            this.date = date;
        }
    }
}
