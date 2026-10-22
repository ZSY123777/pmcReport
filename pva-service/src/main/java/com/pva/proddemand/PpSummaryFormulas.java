package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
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
 * 总结表周数量改为对「投产明细（填写）」的 SUMIFS。
 * 上面的表是产品组不是相干的全部；下面的表只算相干。input 达成为上一行 Real / 再上一行 Plan。
 */
final class PpSummaryFormulas {

    private static final int SUMMARY_HEADER_ROW_0 = 2;
    private static final int WEEK_COL_0 = 7;
    private static final int BATCH_COL_0 = 1;
    private static final int LINE_COL_0 = 2;
    private static final int PROCESS_COL_0 = 3;
    private static final int SECTION_COL_0 = 5;
    private static final int ITEM_COL_0 = 6;
    private static final Pattern MD = Pattern.compile("^(\\d{1,2})/(\\d{1,2})$");
    private static final Pattern YMD = Pattern.compile("^(20\\d{2})[/-](\\d{1,2})[/-](\\d{1,2})$");

    private PpSummaryFormulas() {
    }

    static void apply(Sheet summary, Sheet detail, PpSheetLayout layout, int detailHeaderRow1,
                      int detailDataStart1, int detailDataEnd1) {
        if (summary == null || detail == null || layout == null || detailDataEnd1 < detailDataStart1) {
            return;
        }
        Map<LocalDate, Integer> detailWeeks = weekColumns(detail, detailHeaderRow1);
        if (detailWeeks.isEmpty()) {
            return;
        }
        int headerYear = firstExplicitYear(summary.getRow(SUMMARY_HEADER_ROW_0));
        String quoted = "'" + detail.getSheetName().replace("'", "''") + "'";
        String section = null;
        int last = Math.max(summary.getLastRowNum(), SUMMARY_HEADER_ROW_0);
        for (int r = SUMMARY_HEADER_ROW_0; r <= last; r++) {
            Row row = summary.getRow(r);
            if (row == null) {
                continue;
            }
            String marker = sectionMarker(row);
            if (marker != null) {
                section = marker;
            }
            String item = text(row, ITEM_COL_0);
            if (isRate(item)) {
                writeRate(summary, row, r + 1);
                continue;
            }
            if (!isPlanOrReal(item) || section == null) {
                continue;
            }
            Row header = summary.getRow(SUMMARY_HEADER_ROW_0);
            short cols = header == null ? 0 : header.getLastCellNum();
            for (int c = WEEK_COL_0; c < cols; c++) {
                LocalDate day = headerDate(header == null ? null : header.getCell(c), headerYear, c);
                Integer detailCol1 = day == null ? null : detailWeeks.get(day);
                if (detailCol1 == null) {
                    continue;
                }
                Cell cell = row.getCell(c);
                if (cell == null) {
                    cell = row.createCell(c);
                }
                cell.setCellFormula(sumifs(quoted, r + 1, detailDataStart1, detailDataEnd1, detailCol1, layout, section));
            }
        }
    }

    static String sumifs(String quotedSheet, int summaryRow1, int dataStart1, int dataEnd1, int weekCol1,
                         PpSheetLayout layout, String section) {
        String week = range(quotedSheet, weekCol1, dataStart1, dataEnd1);
        String batch = range(quotedSheet, layout.batchQtyCol + 1, dataStart1, dataEnd1);
        String line = range(quotedSheet, layout.lineTypeCol + 1, dataStart1, dataEnd1);
        String proc = range(quotedSheet, layout.processStageCol + 1, dataStart1, dataEnd1);
        String item = range(quotedSheet, layout.itemCol + 1, dataStart1, dataEnd1);
        String family = range(quotedSheet, layout.productFamilyCol + 1, dataStart1, dataEnd1);
        String base = week + "," + batch + ",B" + summaryRow1 + "," + line + ",C" + summaryRow1 + ","
                + proc + ",D" + summaryRow1 + "," + item + ",G" + summaryRow1;
        String coherent = "SUMIFS(" + base + "," + family + ",\"*相干*\")-SUMIFS(" + base + "," + family
                + ",\"*非相干*\")";
        if ("相干".equals(section)) {
            return coherent;
        }
        return "SUMIFS(" + base + ")-(" + coherent + ")";
    }

    static LocalDate parseLooseDate(String raw, Integer bareYear) {
        if (raw == null) {
            return null;
        }
        String t = raw.trim();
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

    private static Map<LocalDate, Integer> weekColumns(Sheet detail, int headerRow1) {
        Map<LocalDate, Integer> map = new HashMap<>();
        Row header = detail.getRow(headerRow1 - 1);
        if (header == null) {
            return map;
        }
        short last = header.getLastCellNum();
        for (int c = 0; c < last; c++) {
            LocalDate d = PpExportSheetStyles.dateAt(header.getCell(c));
            if (d != null) {
                map.putIfAbsent(d, c + 1);
            }
        }
        return map;
    }

    private static int firstExplicitYear(Row header) {
        if (header == null) {
            return LocalDate.now().getYear();
        }
        short last = header.getLastCellNum();
        for (int c = WEEK_COL_0; c < last; c++) {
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

    private static LocalDate headerDate(Cell cell, int explicitYear, int col0) {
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
            for (int c = WEEK_COL_0; c < col0; c++) {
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

    private static void writeRate(Sheet summary, Row row, int excelRow1) {
        short last = row.getLastCellNum();
        Row header = summary.getRow(SUMMARY_HEADER_ROW_0);
        int cols = header == null ? last : Math.max(last, header.getLastCellNum());
        for (int c = WEEK_COL_0; c < cols; c++) {
            if (header != null && PpExportSheetStyles.dateAt(header.getCell(c)) == null
                    && parseLooseDate(text(header, c), 2000) == null
                    && text(header, c).isEmpty()) {
                continue;
            }
            Cell cell = row.getCell(c);
            if (cell == null) {
                cell = row.createCell(c);
            }
            String col = PpExportTemplateTrim.columnName(c + 1);
            cell.setCellFormula(col + (excelRow1 - 1) + "/" + col + (excelRow1 - 2));
            if (cell.getCellStyle() instanceof XSSFCellStyle) {
                XSSFCellStyle neu = (XSSFCellStyle) summary.getWorkbook().createCellStyle();
                neu.cloneStyleFrom(cell.getCellStyle());
                neu.setDataFormat(summary.getWorkbook().createDataFormat().getFormat("0%"));
                cell.setCellStyle(neu);
            }
        }
    }

    private static String range(String quotedSheet, int col1, int r0, int r1) {
        String c = PpExportTemplateTrim.columnName(col1);
        return quotedSheet + "!" + c + "$" + r0 + ":" + c + "$" + r1;
    }

    private static String sectionMarker(Row row) {
        for (int c = 0; c <= SECTION_COL_0; c++) {
            String hit = markerOf(text(row, c));
            if (hit != null && text(row, ITEM_COL_0).isEmpty()) {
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
        if (t.contains("非相干")) {
            return "非相干";
        }
        if (t.contains("相干")) {
            return "相干";
        }
        return null;
    }

    private static boolean isPlanOrReal(String item) {
        String t = item == null ? "" : item.trim().toLowerCase();
        return (t.contains("plan") || t.contains("real")) && t.contains("input");
    }

    private static boolean isRate(String item) {
        return item != null && item.replace(" ", "").contains("达成");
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
