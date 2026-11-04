package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

    private PpExportSummarySheets() {
    }

    static void applyZip(Map<String, byte[]> zip) {
        if (zip == null || zip.isEmpty()) {
            return;
        }
        patchPivotWeekFields(zip, "xl/pivotTables/pivotTable2.xml",
                "xl/pivotCache/pivotCacheDefinition2.xml");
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
            LocalDate d = weekHeaderDate(header.getCell(c), headerYear, c, sheet, headerRow1);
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
        int oldCount = countDataFields(pivotXml);
        String rebuilt = rebuildDataFields(pivotXml, visible);
        rebuilt = rebuildColItems(rebuilt, visible.size());
        rebuilt = widenPivotLocation(rebuilt, oldCount, visible.size());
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
            String name = m.group(1).trim().replace("//", "/");
            LocalDate d = PpSummaryFormulas.parseLooseDate(name, null);
            if (d == null) {
                d = parseWeekLabel(name);
            }
            if (d != null) {
                out.add(new WeekField(fld, name, d));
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
        Map<Integer, String> existingNames = new LinkedHashMap<>();
        Matcher df = DATA_FIELD.matcher(block.group(1));
        while (df.find()) {
            existingNames.put(Integer.parseInt(df.group(2)), df.group(1));
        }
        StringBuilder inner = new StringBuilder();
        for (WeekField w : visible) {
            String name = existingNames.getOrDefault(w.fld, w.name);
            if (name == null || name.isBlank()) {
                name = w.name;
            }
            inner.append("<dataField name=\"").append(escapeXml(name))
                    .append("\" fld=\"").append(w.fld)
                    .append("\" baseField=\"0\" baseItem=\"0\"/>");
        }
        String neu = "<dataFields count=\"" + visible.size() + "\">" + inner + "</dataFields>";
        return block.replaceFirst(Matcher.quoteReplacement(neu));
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

    private static String widenPivotLocation(String pivotXml, int oldDataFields, int newDataFields) {
        int delta = newDataFields - oldDataFields;
        if (delta == 0 || oldDataFields <= 0) {
            return pivotXml;
        }
        Matcher m = LOCATION_REF.matcher(pivotXml);
        if (!m.find()) {
            return pivotXml;
        }
        int endCol1 = PpExportWeekOutline.colIndex(m.group(4)) + delta;
        if (endCol1 <= 0) {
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
