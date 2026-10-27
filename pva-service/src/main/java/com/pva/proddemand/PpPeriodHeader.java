package com.pva.proddemand;

import com.pva.excel.CellValues;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Date;
import java.util.Locale;
import java.util.regex.Pattern;

final class PpPeriodHeader {

    static final String KIND_WEEK = "WEEK";
    static final String KIND_YEAR_TOTAL = "YEAR_TOTAL";
    static final String KIND_MONTH = "MONTH";

    private static final Pattern CN_MONTH = Pattern.compile("^\\s*(\\d{1,2})\\s*月\\s*$");
    private static final Pattern YEAR_TOTAL = Pattern.compile(".*total.*", Pattern.CASE_INSENSITIVE);
    private static final DateTimeFormatter[] DATE_TEXT = {
            DateTimeFormatter.ofPattern("yyyy/M/d"),
            DateTimeFormatter.ofPattern("yyyy/M/dd"),
            DateTimeFormatter.ofPattern("yyyy/MM/dd")
    };

    final int colNo;
    final String kind;
    final String label;
    final LocalDate periodDate;
    final int monthNum;

    private PpPeriodHeader(int colNo, String kind, String label, LocalDate periodDate, int monthNum) {
        this.colNo = colNo;
        this.kind = kind;
        this.label = label;
        this.periodDate = periodDate;
        this.monthNum = monthNum;
    }

    static PpPeriodHeader parse(Cell cell, int colNo) {
        if (cell == null) {
            return null;
        }
        LocalDate date = readDate(cell);
        if (date != null) {
            return new PpPeriodHeader(colNo, KIND_WEEK, formatWeekLabel(date), date, 0);
        }
        String text = CellValues.rawCellText(cell).trim();
        if (text.isEmpty()) {
            return null;
        }
        java.util.regex.Matcher monthM = CN_MONTH.matcher(text);
        if (monthM.matches()) {
            int m = Integer.parseInt(monthM.group(1));
            return new PpPeriodHeader(colNo, KIND_MONTH, text, null, m);
        }
        if (YEAR_TOTAL.matcher(text).matches()) {
            return new PpPeriodHeader(colNo, KIND_YEAR_TOTAL, text, null, 0);
        }
        LocalDate parsed = parseDateText(text);
        if (parsed != null) {
            return new PpPeriodHeader(colNo, KIND_WEEK, formatWeekLabel(parsed), parsed, 0);
        }
        return null;
    }

    /** 入库只认周日期列；标题含 Total 的年合计等不入库。 */
    boolean importable() {
        return KIND_WEEK.equals(kind);
    }

    private static LocalDate readDate(Cell cell) {
        try {
            if (DateUtil.isCellDateFormatted(cell)) {
                Date d = cell.getDateCellValue();
                if (d != null) {
                    return d.toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
                }
            }
        } catch (Exception ignored) {
            // fall through
        }
        return null;
    }

    /** 表头常见笔误如 {@code 2026//9/8}，导入/合计与导出周列识别共用。 */
    static LocalDate parseWeekLabel(String raw) {
        if (raw == null) {
            return null;
        }
        String t = raw.replace('\u00A0', ' ').trim();
        if (t.isEmpty()) {
            return null;
        }
        t = t.replaceAll("/{2,}", "/");
        for (DateTimeFormatter f : DATE_TEXT) {
            try {
                return LocalDate.parse(t, f);
            } catch (DateTimeParseException ignored) {
                // next
            }
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d{4})/(\\d{1,2})/(\\d{1,2})").matcher(t);
        if (!m.find()) {
            return null;
        }
        try {
            return LocalDate.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)),
                    Integer.parseInt(m.group(3)));
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static LocalDate parseDateText(String text) {
        return parseWeekLabel(text);
    }

    static String formatWeekLabel(LocalDate d) {
        return d.format(DateTimeFormatter.ofPattern("yyyy/M/d", Locale.ROOT));
    }

    /** 把周列表头写成 Excel 日期，避免文本「2026/10/22」和 TODAY() 比错。 */
    static void writeWeekDates(Row header, int fromCol0) {
        if (header == null || fromCol0 < 0) {
            return;
        }
        org.apache.poi.ss.usermodel.Sheet sheet = header.getSheet();
        org.apache.poi.ss.usermodel.Workbook wb = sheet == null ? null : sheet.getWorkbook();
        if (wb == null) {
            return;
        }
        short dateFmt = wb.createDataFormat().getFormat("yyyy/m/d");
        java.util.Map<Short, org.apache.poi.ss.usermodel.CellStyle> byOld = new java.util.HashMap<>();
        int last = Math.max(header.getLastCellNum(), fromCol0);
        for (int c = fromCol0; c < last && c < 260; c++) {
            Cell cell = header.getCell(c);
            PpPeriodHeader ph = parse(cell, c + 1);
            if (ph == null || !KIND_WEEK.equals(ph.kind) || ph.periodDate == null) {
                continue;
            }
            if (cell == null) {
                cell = header.createCell(c);
            }
            if (cell.getCellType() == org.apache.poi.ss.usermodel.CellType.NUMERIC
                    && DateUtil.isCellDateFormatted(cell)) {
                continue;
            }
            cell.setCellValue(java.sql.Date.valueOf(ph.periodDate));
            short oldFmt = cell.getCellStyle() == null ? 0 : cell.getCellStyle().getDataFormat();
            org.apache.poi.ss.usermodel.CellStyle styled = byOld.get(oldFmt);
            if (styled == null) {
                styled = wb.createCellStyle();
                if (cell.getCellStyle() != null) {
                    styled.cloneStyleFrom(cell.getCellStyle());
                }
                styled.setDataFormat(dateFmt);
                byOld.put(oldFmt, styled);
            }
            cell.setCellStyle(styled);
        }
    }
}
