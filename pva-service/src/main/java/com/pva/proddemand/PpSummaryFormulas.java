package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ÃÂ¦ÃÂÃÂ»ÃÂ§ÃÂ»ÃÂÃÂ¨ÃÂ¡ÃÂ¨ÃÂ¥ÃÂÃÂ¨ÃÂ¦ÃÂÃÂ°ÃÂ©ÃÂÃÂÃÂ¥ÃÂÃÂÃÂ¦ÃÂÃÂÃÂ¥ÃÂ¯ÃÂ¹ÃÂ£ÃÂÃÂÃÂ¦ÃÂÃÂÃÂ¤ÃÂºÃÂ§ÃÂ¦ÃÂÃÂÃÂ§ÃÂ»ÃÂÃÂ¯ÃÂ¼ÃÂÃÂ¥ÃÂ¡ÃÂ«ÃÂ¥ÃÂÃÂÃÂ¯ÃÂ¼ÃÂÃÂ£ÃÂÃÂÃÂ§ÃÂÃÂ SUMIFSÃÂ£ÃÂÃÂ
 * ÃÂ¤ÃÂ¸ÃÂÃÂ©ÃÂÃÂ¢ÃÂ§ÃÂÃÂÃÂ¨ÃÂ¡ÃÂ¨ÃÂ¦ÃÂÃÂ¯ÃÂ¤ÃÂºÃÂ§ÃÂ¥ÃÂÃÂÃÂ§ÃÂ»ÃÂÃÂ¤ÃÂ¸ÃÂÃÂ¦ÃÂÃÂ¯ÃÂ§ÃÂÃÂ¸ÃÂ¥ÃÂ¹ÃÂ²ÃÂ§ÃÂÃÂÃÂ¥ÃÂÃÂ¨ÃÂ©ÃÂÃÂ¨ÃÂ¯ÃÂ¼ÃÂÃÂ¤ÃÂ¸ÃÂÃÂ©ÃÂÃÂ¢ÃÂ§ÃÂÃÂÃÂ¨ÃÂ¡ÃÂ¨ÃÂ¥ÃÂÃÂªÃÂ§ÃÂ®ÃÂÃÂ§ÃÂÃÂ¸ÃÂ¥ÃÂ¹ÃÂ²ÃÂ£ÃÂÃÂinput ÃÂ¨ÃÂ¾ÃÂ¾ÃÂ¦ÃÂÃÂÃÂ¤ÃÂ¸ÃÂºÃÂ¤ÃÂ¸ÃÂÃÂ¤ÃÂ¸ÃÂÃÂ¨ÃÂ¡ÃÂ Real / ÃÂ¥ÃÂÃÂÃÂ¤ÃÂ¸ÃÂÃÂ¤ÃÂ¸ÃÂÃÂ¨ÃÂ¡ÃÂ PlanÃÂ£ÃÂÃÂ
 */
final class PpSummaryFormulas {

    private static final int SUMMARY_HEADER_ROW_0 = 2;
    private static final Pattern MD = Pattern.compile("^(\\d{1,2})/(\\d{1,2})$");
    private static final Pattern YMD = Pattern.compile("^(20\\d{2})[/-](\\d{1,2})[/-](\\d{1,2})$");
    private static final Pattern ROW_KEY = Pattern.compile(
            "(?i)(?<![0-9])(1000-xjy|5000|1000)(?![0-9])\\s*(lab|mfg)?\\s*(module\\w*|\u5149\u5b66|optical)?");

    private PpSummaryFormulas() {
    }

    static void apply(Sheet summary, Sheet detail, PpSheetLayout layout, int detailHeaderRow1,
                      int detailDataStart1, int detailDataEnd1) {
        if (summary == null || detail == null || layout == null || detailDataEnd1 < detailDataStart1) {
            return;
        }
        // 总结表头行必须独立探测：明细表头在第 1 行不代表总结表也在第 1 行
        // （总结第 1 行是导出横幅，日期表头通常在第 2/3 行）。
        int summaryHeaderRow0 = probeHeaderRow0(summary);
        if (summaryHeaderRow0 < 0) {
            summaryHeaderRow0 = SUMMARY_HEADER_ROW_0;
        }
        Map<LocalDate, Integer> detailWeeks = weekColumns(detail, detailHeaderRow1);
        if (detailWeeks.isEmpty()) {
            return;
        }
        int[] cols = detectCols(summary);
        int labelCol0 = cols[0];
        int itemCol0 = cols[1];
        int weekFrom0 = cols[2];
        int headerYear = firstExplicitYear(summary.getRow(summaryHeaderRow0), weekFrom0);
        String quoted = "'" + detail.getSheetName().replace("'", "''") + "'";
        // 模版上半区常在「非相干产品」标记之前：与明细筛选「取消勾选相干」一致，默认按非相干汇总。
        String section = "\u975e\u76f8\u5e72";
        String label = "";
        int last = Math.max(summary.getLastRowNum(), summaryHeaderRow0);
        for (int r = summaryHeaderRow0; r <= last; r++) {
            Row row = summary.getRow(r);
            if (row == null) {
                continue;
            }
            String marker = markerInRow(row, itemCol0);
            if (marker != null) {
                section = marker;
            }
            String rowLabel = text(row, labelCol0);
            if (parseRowKey(rowLabel) != null) {
                label = rowLabel;
            }
            String item = text(row, itemCol0);
            if (isRate(item)) {
                writeRate(summary, row, r + 1, weekFrom0, headerYear);
                continue;
            }
            String[] key = parseRowKey(label);
            if (!isPlanOrReal(item) || key == null) {
                continue;
            }
            Row header = summary.getRow(summaryHeaderRow0);
            short headerLast = header == null ? 0 : header.getLastCellNum();
            CellStyle rowStyle = styleOf(row.getCell(weekFrom0));
            for (int c = weekFrom0; c < headerLast; c++) {
                Cell headCell = header == null ? null : header.getCell(c);
                if (PpExportSummarySheets.isSummaryJunkHeaderText(text(header, c))) {
                    continue;
                }
                LocalDate day = headerDate(headCell, headerYear, c, weekFrom0);
                if (day == null) {
                    continue;
                }
                Integer detailCol1 = matchDetailWeekColumn(day, detailWeeks);
                if (detailCol1 == null) {
                    continue;
                }
                Cell cell = row.getCell(c);
                if (cell == null) {
                    cell = row.createCell(c);
                }
                if (rowStyle != null && (cell.getCellStyle() == null || cell.getCellStyle().getIndex() == 0)) {
                    cell.setCellStyle(rowStyle);
                }
                // 按要求：数据用公式匹配（表头先按明细周列写入带年份的日期）
                cell.setCellFormula(sumifs(quoted, r + 1, itemCol0, detailDataStart1, detailDataEnd1,
                        detailCol1, layout, section, key[0], key[1], key[2]));
            }
        }
    }

    /**
     * 直接从明细逐行取数并聚合（等价于原来 SUMIFS 的语义）：
     * 匹配 厂区 + 线别 + 制程 + Item + 周列，
     * 相干 = 产品组恰为「相干」；非相干 = 全部 - 相干。
     */
    static double summaryValue(Sheet detail, int detailHeaderRow1, PpSheetLayout layout,
                               int dataStart1, int dataEnd1, int weekCol1, String section,
                               String factory, String line, String process) {
        double all = 0d;
        double coherent = 0d;
        int weekCol0 = weekCol1 - 1;
        int batchCol0 = layout.batchQtyCol;
        int lineCol0 = layout.lineTypeCol;
        int procCol0 = layout.processStageCol;
        int itemCol0 = layout.itemCol;
        int familyCol0 = layout.productFamilyCol;
        for (int r = dataStart1; r <= dataEnd1; r++) {
            Row row = detail.getRow(r - 1);
            if (row == null) {
                continue;
            }
            if (!eq(row, batchCol0, factory) || !eq(row, lineCol0, line)) {
                continue;
            }
            if (!eq(row, procCol0, process)) {
                continue;
            }
            double v = num(row, weekCol0);
            if (v == 0d) {
                continue;
            }
            all += v;
            if ("\u76f8\u5e72".equals(text(row, familyCol0))) {
                coherent += v;
            }
        }
        return "\u76f8\u5e72".equals(section) ? coherent : all - coherent;
    }

    private static boolean eq(Row row, int col0, String want) {
        if (col0 < 0 || want == null) {
            return false;
        }
        String got = text(row, col0);
        if (got.equalsIgnoreCase(want)) {
            return true;
        }
        // 厂区 1000 可能写成 1000.0
        if (got.endsWith(".0")) {
            got = got.substring(0, got.length() - 2);
        }
        return got.equalsIgnoreCase(want);
    }

    private static double num(Row row, int col0) {
        if (row == null || col0 < 0) {
            return 0d;
        }
        Cell cell = row.getCell(col0);
        if (cell == null) {
            return 0d;
        }
        CellType t = cell.getCellType();
        if (t == CellType.FORMULA) {
            t = cell.getCachedFormulaResultType();
        }
        if (t == CellType.NUMERIC) {
            try {
                return cell.getNumericCellValue();
            } catch (RuntimeException ignored) {
                return 0d;
            }
        }
        String s = text(row, col0).replace(",", "").trim();
        if (s.isEmpty() || "-".equals(s)) {
            return 0d;
        }
        try {
            return Double.parseDouble(s);
        } catch (NumberFormatException ex) {
            return 0d;
        }
    }

    static String sumifs(String quotedSheet, int summaryRow1, int dataStart1, int dataEnd1, int weekCol1,
                         PpSheetLayout layout, String section) {
        return sumifs(quotedSheet, summaryRow1, 2, dataStart1, dataEnd1, weekCol1, layout, section,
                "1000", "Lab", "Module");
    }

    static String sumifs(String quotedSheet, int summaryRow1, int itemCol0, int dataStart1, int dataEnd1,
                         int weekCol1, PpSheetLayout layout, String section,
                         String factory, String line, String process) {
        String week = range(quotedSheet, weekCol1, dataStart1, dataEnd1);
        String batch = range(quotedSheet, layout.batchQtyCol + 1, dataStart1, dataEnd1);
        String lineR = range(quotedSheet, layout.lineTypeCol + 1, dataStart1, dataEnd1);
        String proc = range(quotedSheet, layout.processStageCol + 1, dataStart1, dataEnd1);
        String item = range(quotedSheet, layout.itemCol + 1, dataStart1, dataEnd1);
        String family = range(quotedSheet, layout.productFamilyCol + 1, dataStart1, dataEnd1);
        String itemCell = PpExportTemplateTrim.columnName(itemCol0 + 1) + summaryRow1;
        StringBuilder base = new StringBuilder();
        base.append(week).append(",").append(item).append(",").append(itemCell);
        if (factory != null && !factory.isEmpty()) {
            base.append(",").append(batch).append(",\"").append(factory.replace("\"", "")).append("\"");
        }
        if (line != null && !line.isEmpty()) {
            base.append(",").append(lineR).append(",\"").append(line.replace("\"", "")).append("\"");
        }
        if (process != null && !process.isEmpty()) {
            base.append(",").append(proc).append(",\"").append(process.replace("\"", "")).append("\"");
        }
        String all = "SUMIFS(" + base + ")";
        // 与投产逻辑一致：产品组恰为「相干」才归入相干，其它（800G、AOC 等）均为非相干。
        String coherentOnly = "SUMIFS(" + base + "," + family + ",\"\u76f8\u5e72\")";
        if ("\u76f8\u5e72".equals(section)) {
            return coherentOnly;
        }
        return all + "-" + coherentOnly;
    }

    static String[] parseRowKey(String raw) {
        if (raw == null) {
            return null;
        }
        Matcher m = ROW_KEY.matcher(raw.replace("\u3000", " ").trim());
        if (!m.find()) {
            return null;
        }
        String factory = m.group(1).toUpperCase().startsWith("1000-X") ? "1000-XJY" : m.group(1);
        String line = m.group(2) == null ? "" : capitalizeLine(m.group(2));
        String process = normalizeProcess(m.group(3));
        if (factory.isEmpty()) {
            return null;
        }
        return new String[]{factory, line, process};
    }

    static LocalDate parseLooseDate(String raw, Integer bareYear) {
        if (raw == null) {
            return null;
        }
        String t = raw.trim().replace("//", "/");
        if (t.isEmpty()) {
            return null;
        }
        Matcher ymd = YMD.matcher(t);
        if (ymd.matches()) {
            return LocalDate.of(Integer.parseInt(ymd.group(1)), Integer.parseInt(ymd.group(2)),
                    Integer.parseInt(ymd.group(3)));
        }
        Matcher md = MD.matcher(t);
        if (md.matches() && bareYear != null) {
            return LocalDate.of(bareYear, Integer.parseInt(md.group(1)), Integer.parseInt(md.group(2)));
        }
        try {
            return LocalDate.parse(t, DateTimeFormatter.ISO_LOCAL_DATE);
        } catch (DateTimeParseException ex) {
            return null;
        }
    }

    /** 总结与明细周列对齐（支持 M/D 与 yyyy/M/d 混用）。 */
    static Integer matchDetailWeekColumn(LocalDate summaryDay, Map<LocalDate, Integer> detailWeeks) {
        if (summaryDay == null || detailWeeks == null || detailWeeks.isEmpty()) {
            return null;
        }
        Integer exact = detailWeeks.get(summaryDay);
        if (exact != null) {
            return exact;
        }
        for (Map.Entry<LocalDate, Integer> e : detailWeeks.entrySet()) {
            LocalDate d = e.getKey();
            if (d.getYear() == summaryDay.getYear()
                    && d.getMonthValue() == summaryDay.getMonthValue()
                    && d.getDayOfMonth() == summaryDay.getDayOfMonth()) {
                return e.getValue();
            }
        }
        return null;
    }

    static Map<LocalDate, Integer> detailWeekColumnMap(Sheet detail, int headerRow1) {
        return weekColumns(detail, headerRow1);
    }

    private static Map<LocalDate, Integer> weekColumns(Sheet detail, int headerRow1) {
        Map<LocalDate, Integer> map = new HashMap<>();
        Row header = detail.getRow(headerRow1 - 1);
        if (header == null) {
            return map;
        }
        int last = Math.max(header.getLastCellNum(), 220);
        for (int c = 0; c < last; c++) {
            LocalDate d = PpDetailExportFormulas.weekDateAtColumn(detail, headerRow1, c);
            if (d == null) {
                d = PpExportSheetStyles.dateAt(header.getCell(c));
            }
            if (d == null) {
                d = parseLooseDate(text(header, c), null);
            }
            if (d != null) {
                map.putIfAbsent(d, c + 1);
            }
        }
        return map;
    }

    /**
     * 总结表头行探测（0-based）：前 12 行里「日期格最多」的那一行。
     * 总结表的周表头常是文本（如 " 5/8"），不能只用数值日期判断。
     */
    private static int probeHeaderRow0(Sheet summary) {
        if (summary == null) {
            return -1;
        }
        int bestRow0 = -1;
        int bestCount = 0;
        int scan = Math.min(summary.getLastRowNum(), 12);
        for (int r = 0; r <= scan; r++) {
            Row row = summary.getRow(r);
            if (row == null) {
                continue;
            }
            int n = 0;
            short last = row.getLastCellNum();
            for (int c = 0; c < Math.min(last, 240); c++) {
                if (looksLikeWeekHeader(row.getCell(c))) {
                    n++;
                }
            }
            if (n > bestCount) {
                bestCount = n;
                bestRow0 = r;
            }
        }
        return bestCount >= 3 ? bestRow0 : -1;
    }

    private static boolean looksLikeWeekHeader(Cell cell) {
        if (cell == null) {
            return false;
        }
        if (PpExportSheetStyles.dateAt(cell) != null) {
            return true;
        }
        String t = textCell(cell).trim();
        if (t.isEmpty()) {
            return false;
        }
        return MD.matcher(t).matches() || YMD.matcher(t).matches();
    }

    private static int[] detectCols(Sheet summary) {
        int itemCol = 2;
        int labelCol = 1;
        int weekFrom = 3;
        int last = Math.max(summary.getLastRowNum(), 4);
        for (int r = 3; r <= Math.min(last, 50); r++) {
            Row row = summary.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = 0; c <= 8; c++) {
                String t = text(row, c);
                if (isPlanOrReal(t) || isRate(t)) {
                    itemCol = c;
                    break;
                }
            }
        }
        for (int c = 0; c <= itemCol; c++) {
            for (int r = 3; r <= Math.min(last, 50); r++) {
                if (parseRowKey(text(summary.getRow(r), c)) != null) {
                    labelCol = c;
                    break;
                }
            }
        }
        Row header = summary.getRow(SUMMARY_HEADER_ROW_0);
        if (header != null) {
            short cols = header.getLastCellNum();
            for (int c = 0; c < cols; c++) {
                if (headerDate(header.getCell(c), 2026, c, 0) != null) {
                    weekFrom = c;
                    break;
                }
            }
        }
        return new int[]{labelCol, itemCol, weekFrom};
    }

    private static int firstExplicitYear(Row header, int weekFrom0) {
        if (header == null) {
            return LocalDate.now().getYear();
        }
        short last = header.getLastCellNum();
        for (int c = weekFrom0; c < last; c++) {
            LocalDate d = PpExportSheetStyles.dateAt(header.getCell(c));
            if (d != null) {
                return d.getYear();
            }
            LocalDate parsed = parseLooseDate(text(header, c), null);
            if (parsed != null) {
                return parsed.getYear();
            }
        }
        return LocalDate.now().getYear();
    }

    private static LocalDate headerDate(Cell cell, int explicitYear, int col0, int weekFrom0) {
        LocalDate direct = PpExportSheetStyles.dateAt(cell);
        if (direct != null) {
            return direct;
        }
        if (cell == null) {
            return null;
        }
        String raw = cell.getCellType() == CellType.STRING ? cell.getStringCellValue() : textCell(cell);
        boolean beforeExplicit = true;
        Row row = cell.getRow();
        if (row != null) {
            for (int c = weekFrom0; c < col0; c++) {
                if (parseLooseDate(text(row, c), null) != null || PpExportSheetStyles.dateAt(row.getCell(c)) != null) {
                    String t = text(row, c);
                    if (YMD.matcher(t.trim()).matches() || PpExportSheetStyles.dateAt(row.getCell(c)) != null) {
                        beforeExplicit = false;
                        break;
                    }
                }
            }
        }
        Integer year = beforeExplicit ? explicitYear - 1 : explicitYear;
        return parseLooseDate(raw, year);
    }

    private static void writeRate(Sheet summary, Row row, int excelRow1, int weekFrom0, int headerYear) {
        Row header = summary.getRow(SUMMARY_HEADER_ROW_0);
        int cols = header == null ? row.getLastCellNum() : Math.max(row.getLastCellNum(), header.getLastCellNum());
        CellStyle rowStyle = styleOf(row.getCell(weekFrom0));
        for (int c = weekFrom0; c < cols; c++) {
            if (header == null) {
                continue;
            }
            if (PpExportSummarySheets.isSummaryJunkHeaderText(text(header, c))) {
                continue;
            }
            LocalDate day = headerDate(header.getCell(c), headerYear, c, weekFrom0);
            if (day == null) {
                continue;
            }
            Cell cell = row.getCell(c);
            if (cell == null) {
                cell = row.createCell(c);
            }
            if (rowStyle != null && (cell.getCellStyle() == null || cell.getCellStyle().getIndex() == 0)) {
                cell.setCellStyle(rowStyle);
            }
            String col = PpExportTemplateTrim.columnName(c + 1);
            cell.setCellFormula("IFERROR(" + col + (excelRow1 - 1) + "/" + col + (excelRow1 - 2) + ",\"-\")");
            if (cell.getCellStyle() instanceof XSSFCellStyle) {
                XSSFCellStyle neu = (XSSFCellStyle) summary.getWorkbook().createCellStyle();
                neu.cloneStyleFrom(cell.getCellStyle());
                neu.setDataFormat(summary.getWorkbook().createDataFormat().getFormat("0%"));
                cell.setCellStyle(neu);
            }
        }
    }

    private static org.apache.poi.ss.usermodel.CellStyle styleOf(Cell cell) {
        return cell == null ? null : cell.getCellStyle();
    }

    private static String range(String quotedSheet, int col1, int r0, int r1) {
        String c = PpExportTemplateTrim.columnName(col1);
        return quotedSheet + "!" + c + "$" + r0 + ":" + c + "$" + r1;
    }

    private static String markerInRow(Row row, int itemCol0) {
        int last = Math.max(itemCol0, 6);
        for (int c = 0; c <= last; c++) {
            String hit = markerOf(text(row, c));
            if (hit != null) {
                return hit;
            }
        }
        return null;
    }

    static String markerOf(String text) {
        if (text == null) {
            return null;
        }
        String t = text.replace(" ", "").replace("\u3000", "");
        if (t.contains("\u975e\u76f8\u5e72")) {
            return "\u975e\u76f8\u5e72";
        }
        if (t.contains("\u76f8\u5e72")) {
            return "\u76f8\u5e72";
        }
        return null;
    }

    private static boolean isPlanOrReal(String item) {
        String t = item == null ? "" : item.trim().toLowerCase();
        return (t.contains("plan") || t.contains("real")) && t.contains("input");
    }

    private static boolean isRate(String item) {
        return item != null && item.replace(" ", "").contains("\u8fbe\u6210");
    }

    private static String capitalizeLine(String line) {
        String t = line.trim();
        if (t.equalsIgnoreCase("lab")) {
            return "Lab";
        }
        if (t.equalsIgnoreCase("mfg")) {
            return "MFG";
        }
        return t;
    }

    private static String normalizeProcess(String process) {
        if (process == null || process.isEmpty()) {
            return "";
        }
        String t = process.trim();
        if (t.toLowerCase().contains("module")) {
            return "Module";
        }
        if (t.contains("\u5149\u5b66") || t.toLowerCase().contains("optical")) {
            return "\u5149\u5b66";
        }
        return t;
    }

    private static String text(Row row, int col0) {
        if (row == null) {
            return "";
        }
        return textCell(row.getCell(col0));
    }

    private static String textCell(Cell cell) {
        if (cell == null) {
            return "";
        }
        try {
            return com.pva.excel.CellValues.rawCellText(cell).trim();
        } catch (RuntimeException ex) {
            return "";
        }
    }
}
