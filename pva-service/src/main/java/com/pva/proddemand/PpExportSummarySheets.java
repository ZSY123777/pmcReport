package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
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
     * 总结周列按明细周日期从左到右全量写出 {@code yyyy/M/d}（可超过模版 BW）。
     * 非相干表头（约第 3 行）与相干表头（「相干产品」行）写成同一套日期，并清空右侧模版残留周列。
     */
    static void syncWeekHeadersFromDetail(Sheet summary, Sheet detail, int summaryHeaderRow1, int detailHeaderRow1) {
        if (summary == null || detail == null) {
            return;
        }
        Row sumHeader = summary.getRow(summaryHeaderRow1 - 1);
        if (sumHeader == null) {
            return;
        }
        List<LocalDate> weeks = listDetailWeekDates(detail, detailHeaderRow1);
        System.out.println("[sumSync] weeks=" + weeks.size()
                + " first=" + (weeks.isEmpty() ? null : weeks.get(0)));
        if (weeks.isEmpty()) {
            return;
        }
        int weekFrom0 = detectWeekFromCol(sumHeader, summary, summaryHeaderRow1);
        System.out.println("[sumSync] detectWeekFromCol=" + weekFrom0
                + " lastCellNum=" + sumHeader.getLastCellNum());
        if (weekFrom0 < 0) {
            weekFrom0 = fallbackWeekFromCol(sumHeader);
            System.out.println("[sumSync] fallbackWeekFromCol=" + weekFrom0);
        }
        if (weekFrom0 < 0) {
            return;
        }
        List<Integer> headerRows1 = findWeekHeaderRows1(summary, summaryHeaderRow1, weekFrom0);
        CellStyle headerStyle = styleOf(sumHeader.getCell(weekFrom0));
        int refWidth = summary.getColumnWidth(weekFrom0);
        int oldLast = Math.max(0, (int) sumHeader.getLastCellNum());
        for (Integer headerRow1 : headerRows1) {
            Row header = summary.getRow(headerRow1 - 1);
            if (header == null) {
                header = summary.createRow(headerRow1 - 1);
            }
            int rowWeekFrom0 = detectWeekFromCol(header, summary, headerRow1);
            if (rowWeekFrom0 < 0) {
                rowWeekFrom0 = weekFrom0;
            }
            CellStyle rowHeaderStyle = styleOf(header.getCell(rowWeekFrom0));
            if (rowHeaderStyle == null || rowHeaderStyle.getIndex() == 0) {
                rowHeaderStyle = headerStyle;
            }
            for (int i = 0; i < weeks.size(); i++) {
                int c = rowWeekFrom0 + i;
                Cell cell = header.getCell(c);
                if (cell == null) {
                    cell = header.createCell(c);
                } else {
                    cell.setBlank();
                }
                cell.setCellValue(WEEK_HEADER.format(weeks.get(i)));
                if (rowHeaderStyle != null) {
                    cell.setCellStyle(rowHeaderStyle);
                }
                if (refWidth > 0) {
                    summary.setColumnWidth(c, refWidth);
                }
            }
            int newEnd = rowWeekFrom0 + weeks.size();
            int rowOldLast = Math.max(oldLast, Math.max((int) header.getLastCellNum(), newEnd + 32));
            for (int c = newEnd; c < rowOldLast; c++) {
                Cell cell = header.getCell(c);
                if (cell == null) {
                    continue;
                }
                cell.setBlank();
                if (headerRow1 == summaryHeaderRow1) {
                    clearSummaryColumnData(summary, summaryHeaderRow1, c);
                }
                summary.setColumnHidden(c, true);
            }
        }
    }

    /** 明细第 3 行周列日期（跳过 Total / 月带），按时间排序。 */
    static List<LocalDate> listDetailWeekDates(Sheet detail, int detailHeaderRow1) {
        LinkedHashMap<LocalDate, Integer> ordered = new LinkedHashMap<>();
        if (detail == null) {
            return List.of();
        }
        int start0 = 0;
        Row header = detail.getRow(detailHeaderRow1 - 1);
        if (header != null) {
            short last = header.getLastCellNum();
            for (int c = 0; c < last; c++) {
                String t = com.pva.excel.CellValues.rawCellText(header.getCell(c)).trim();
                if ("Item".equalsIgnoreCase(t) || "AVG".equalsIgnoreCase(t)) {
                    start0 = c + 1;
                    break;
                }
            }
        }
        List<PpPeriodHeader> importWeeks = PpPeriodHeader.listImportWeeks(detail, detailHeaderRow1, start0);
        for (PpPeriodHeader ph : importWeeks) {
            if (ph != null && ph.periodDate != null) {
                ordered.putIfAbsent(ph.periodDate, ph.colNo);
            }
        }
        if (ordered.isEmpty()) {
            Map<LocalDate, Integer> fallback = PpSummaryFormulas.detailWeekColumnMap(detail, detailHeaderRow1);
            List<LocalDate> weeks = new ArrayList<>(fallback.keySet());
            Collections.sort(weeks);
            return weeks;
        }
        return new ArrayList<>(ordered.keySet());
    }

    /**
     * 非相干主表头 + 「相干产品」段表头（1-based）。
     * 只认区段标题，避免 Plan/Real/达成 公式行被当成表头覆写。
     */
    static List<Integer> findWeekHeaderRows1(Sheet summary, int primaryHeaderRow1, int weekFrom0) {
        List<Integer> out = new ArrayList<>();
        if (summary == null) {
            return out;
        }
        out.add(primaryHeaderRow1);
        int last = summary.getLastRowNum();
        int scanTo = Math.max(weekFrom0 + 2, 12);
        for (int r = 0; r <= last; r++) {
            int row1 = r + 1;
            if (row1 == primaryHeaderRow1) {
                continue;
            }
            Row row = summary.getRow(r);
            if (row == null) {
                continue;
            }
            if (isCoherentSectionHeaderRow(row, scanTo)) {
                out.add(row1);
            }
        }
        return out;
    }

    private static boolean isCoherentSectionHeaderRow(Row row, int scanTo) {
        for (int c = 0; c <= scanTo; c++) {
            String t = com.pva.excel.CellValues.rawCellText(row.getCell(c)).trim()
                    .replace(" ", "").replace("\u3000", "");
            if (t.isEmpty()) {
                continue;
            }
            String low = t.toLowerCase(java.util.Locale.ROOT);
            if ((low.contains("plan") || low.contains("real")) && low.contains("input")) {
                return false;
            }
            if (t.contains("达成")) {
                return false;
            }
            if (t.contains("非相干")) {
                continue;
            }
            if (t.contains("相干产品") || "相干".equals(t)) {
                return true;
            }
        }
        return false;
    }

    /** 表头找不到可解析周日期时：落在 Item/标签列之后的第一列。 */
    private static int fallbackWeekFromCol(Row sumHeader) {
        if (sumHeader == null) {
            return -1;
        }
        short last = sumHeader.getLastCellNum();
        for (int c = 0; c < last; c++) {
            String t = com.pva.excel.CellValues.rawCellText(sumHeader.getCell(c)).trim();
            if (t.isEmpty()) {
                continue;
            }
            String low = t.toLowerCase(java.util.Locale.ROOT);
            if (low.contains("item") || low.contains("plan") || low.contains("real")
                    || t.contains("非相干") || t.contains("相干") || t.contains("达成")) {
                continue;
            }
            if (PpSummaryFormulas.parseLooseDate(t, 2026) != null
                    || PpExportSheetStyles.dateAt(sumHeader.getCell(c)) != null) {
                return c;
            }
        }
        for (int c = 0; c < Math.min(last, 16); c++) {
            String t = com.pva.excel.CellValues.rawCellText(sumHeader.getCell(c)).trim();
            if (t.contains("非相干") || t.contains("相干") || "Item".equalsIgnoreCase(t)) {
                return c + 1;
            }
        }
        return last > 3 ? 3 : -1;
    }

    /**
     * 模版 BW 之后新扩的周列：逐行复制左侧样板列样式（表头蓝底、斑马纹、千分位、达成率%）。
     * 在写完 SUMIFS / 达成率之后再调，否则新格子仍是无样式。
     */
    static void alignWeekColumnStyles(Sheet summary, int headerRow1) {
        if (summary == null) {
            return;
        }
        Row header = summary.getRow(headerRow1 - 1);
        if (header == null) {
            return;
        }
        int weekFrom0 = detectWeekFromCol(header, summary, headerRow1);
        if (weekFrom0 < 0) {
            return;
        }
        short lastCell = header.getLastCellNum();
        int weekEnd0Exclusive = weekFrom0;
        int headerYear = PpSummaryReportWindow.end().getYear();
        for (int c = weekFrom0; c < lastCell; c++) {
            if (weekHeaderDate(header.getCell(c), headerYear, c, summary, headerRow1) != null) {
                weekEnd0Exclusive = c + 1;
            }
        }
        if (weekEnd0Exclusive <= weekFrom0) {
            return;
        }
        int styleRef0 = weekFrom0;
        for (int c = weekFrom0; c < Math.min(weekEnd0Exclusive, weekFrom0 + 12); c++) {
            CellStyle st = styleOf(header.getCell(c));
            if (st != null && st.getIndex() != 0) {
                styleRef0 = c;
                break;
            }
        }
        int refWidth = summary.getColumnWidth(styleRef0);
        for (int c = weekFrom0; c < weekEnd0Exclusive; c++) {
            if (refWidth > 0) {
                summary.setColumnWidth(c, refWidth);
            }
        }
        int last = summary.getLastRowNum();
        for (int r = 0; r <= last; r++) {
            Row row = summary.getRow(r);
            if (row == null) {
                continue;
            }
            CellStyle refStyle = styleOf(row.getCell(styleRef0));
            if (refStyle == null) {
                continue;
            }
            for (int c = weekFrom0; c < weekEnd0Exclusive; c++) {
                Cell cell = row.getCell(c);
                if (cell == null) {
                    continue;
                }
                CellStyle cur = cell.getCellStyle();
                if (cur == null || cur.getIndex() == 0) {
                    cell.setCellStyle(refStyle);
                }
            }
        }
    }

    private static CellStyle styleOf(Cell cell) {
        return cell == null ? null : cell.getCellStyle();
    }

    /** 总结表头第一列周日期（跳过标签列）。 */
    static int detectWeekFromCol(Row sumHeader, Sheet summary, int summaryHeaderRow1) {
        if (sumHeader == null) {
            return -1;
        }
        int headerYear = PpSummaryReportWindow.end().getYear();
        short last = sumHeader.getLastCellNum();
        for (int c = 0; c < last; c++) {
            Cell cell = sumHeader.getCell(c);
            if (cell == null || isSummaryAuxDuplicateHeader(cell)) {
                continue;
            }
            if (weekHeaderDate(cell, headerYear, c, summary, summaryHeaderRow1) != null) {
                return c;
            }
        }
        return -1;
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
        alignWeekColumnStyles(summary, SUMMARY_HEADER_ROW_1);
        trimWeekColumns(summary, SUMMARY_HEADER_ROW_1);
        applySummaryAutoFilter(summary, SUMMARY_HEADER_ROW_1);
    }

    /** 总结行数少：非相干 + 相干两段都进筛选，周列扩到同步后的最后一列。 */
    static void applySummaryAutoFilter(Sheet summary, int primaryHeaderRow1) {
        if (summary == null) {
            return;
        }
        Row header = summary.getRow(primaryHeaderRow1 - 1);
        if (header == null) {
            return;
        }
        int weekFrom0 = detectWeekFromCol(header, summary, primaryHeaderRow1);
        if (weekFrom0 < 0) {
            return;
        }
        int headerYear = PpSummaryReportWindow.end().getYear();
        int weekEnd0 = weekFrom0;
        short lastCell = header.getLastCellNum();
        for (int c = weekFrom0; c < lastCell; c++) {
            if (weekHeaderDate(header.getCell(c), headerYear, c, summary, primaryHeaderRow1) != null) {
                weekEnd0 = c;
            }
        }
        int lastRow0 = Math.max(primaryHeaderRow1 - 1, summary.getLastRowNum());
        for (int r = summary.getLastRowNum(); r >= primaryHeaderRow1 - 1; r--) {
            Row row = summary.getRow(r);
            if (row == null) {
                continue;
            }
            boolean any = false;
            for (int c = 0; c <= weekEnd0; c++) {
                Cell cell = row.getCell(c);
                if (cell != null && cell.getCellType() != CellType.BLANK) {
                    any = true;
                    break;
                }
            }
            if (any) {
                lastRow0 = r;
                break;
            }
        }
        int filterFrom0 = Math.max(0, weekFrom0 - 2);
        summary.setAutoFilter(new org.apache.poi.ss.util.CellRangeAddress(
                primaryHeaderRow1 - 1, lastRow0, filterFrom0, weekEnd0));
    }

    /**
     * 报告窗外的周列隐藏但保留数值/公式；仅残留脏表头列清空。
     */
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
            sheet.setColumnHidden(c, !PpSummaryReportWindow.contains(d));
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
