package com.pva.proddemand;

import com.pva.excel.CellValues;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DateUtil;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

final class PpPeriodHeader {

    static final String KIND_WEEK = "WEEK";
    static final String KIND_YEAR_TOTAL = "YEAR_TOTAL";
    static final String KIND_MONTH = "MONTH";

    private static final Pattern CN_MONTH = Pattern.compile("^\\s*(\\d{1,2})\\s*月\\s*$");
    private static final Pattern BARE_MONTH = Pattern.compile("^([1-9]|1[0-2])$");
    private static final Pattern YEAR_TOTAL = Pattern.compile(".*total.*", Pattern.CASE_INSENSITIVE);
    private static final int IMPORT_WEEK_SCAN_COLS = 140;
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

    static PpPeriodHeader importWeek(int colNo, LocalDate periodDate) {
        String label = periodDate == null ? "" : periodDate.toString();
        return new PpPeriodHeader(colNo, KIND_WEEK, label, periodDate, 0);
    }

    static List<PpPeriodHeader> listImportWeeks(Row headerRow3, int startCol0) {
        return listImportWeeks(null, PpPlanSheetRows.HEADER_ROW_1, startCol0, headerRow3);
    }

    /**
     * 导入专用：周列日期与导出 {@link PpDetailExportFormulas#weekDateAtColumn} 对齐（第 3 行 + 日期带回落）。
     */
    static List<PpPeriodHeader> listImportWeeks(Sheet sheet, int headerRow1, int startCol0) {
        Row headerRow3 = sheet == null ? null : sheet.getRow(headerRow1 - 1);
        return listImportWeeks(sheet, headerRow1, startCol0, headerRow3);
    }

    private static List<PpPeriodHeader> listImportWeeks(Sheet sheet, int headerRow1, int startCol0, Row headerRow3) {
        if (headerRow3 == null || startCol0 < 0) {
            return List.of();
        }
        Map<Integer, PpPeriodHeader> byCol = new LinkedHashMap<>();
        int limit = Math.min(Math.max(headerRow3.getLastCellNum(), startCol0 + 1),
                startCol0 + IMPORT_WEEK_SCAN_COLS);
        int blankStreak = 0;
        for (int c = startCol0; c < limit; c++) {
            if (isNonWeekBandText(headerRow3.getCell(c))) {
                blankStreak++;
                if (blankStreak >= 16 && !byCol.isEmpty()) {
                    break;
                }
                continue;
            }
            PpPeriodHeader ph = resolveImportWeekAt(sheet, headerRow1, c, headerRow3.getCell(c));
            if (ph == null) {
                blankStreak++;
                if (blankStreak >= 16 && !byCol.isEmpty()) {
                    break;
                }
                continue;
            }
            blankStreak = 0;
            byCol.put(c + 1, ph);
        }
        return new ArrayList<>(byCol.values());
    }

    private static boolean isNonWeekBandText(Cell cell) {
        if (cell == null) {
            return false;
        }
        String text = CellValues.rawCellText(cell).trim();
        if (text.isEmpty()) {
            return false;
        }
        return YEAR_TOTAL.matcher(text).matches() || CN_MONTH.matcher(text).matches()
                || BARE_MONTH.matcher(text).matches();
    }

    private static PpPeriodHeader resolveImportWeekAt(Sheet sheet, int headerRow1, int col0, Cell row3Cell) {
        LocalDate d = sheet == null ? null : PpDetailExportFormulas.weekDateAtColumn(sheet, headerRow1, col0);
        if (d != null && isPlanWeekColumn(new PpPeriodHeader(col0 + 1, KIND_WEEK, formatWeekLabel(d), d, 0))) {
            return new PpPeriodHeader(col0 + 1, KIND_WEEK, formatWeekLabel(d), d, 0);
        }
        PpPeriodHeader ph = parseRow3Week(row3Cell, col0 + 1);
        if (ph != null && ph.importable()) {
            return ph;
        }
        return null;
    }

    static PpPeriodHeader parseRow3Week(Cell cell, int colNo) {
        if (cell == null) {
            return null;
        }
        String text = CellValues.rawCellText(cell).trim();
        if (!text.isEmpty()) {
            if (YEAR_TOTAL.matcher(text).matches()) {
                return null;
            }
            if (CN_MONTH.matcher(text).matches() || BARE_MONTH.matcher(text).matches()) {
                return null;
            }
        }
        PpPeriodHeader ph = parse(cell, colNo);
        if (ph != null && ph.importable()) {
            return ph;
        }
        return null;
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

    /** 仅周列入库；Total / 月汇总由展示与导出按周列重算。 */
    boolean importable() {
        return isPlanWeekColumn(this);
    }

    /** 计划周列：1/8/15/22 锚点；排除月汇总、Total 及公式 SUM 列。 */
    static boolean isPlanWeekColumn(PpPeriodHeader ph) {
        if (ph == null || !KIND_WEEK.equals(ph.kind) || ph.periodDate == null) {
            return false;
        }
        int dom = ph.periodDate.getDayOfMonth();
        return dom == 1 || dom == 8 || dom == 15 || dom == 22;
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
        try {
            org.apache.poi.ss.usermodel.CellType type = cell.getCellType();
            if (type == org.apache.poi.ss.usermodel.CellType.FORMULA) {
                type = cell.getCachedFormulaResultType();
            }
            if (type == org.apache.poi.ss.usermodel.CellType.NUMERIC) {
                double v = cell.getNumericCellValue();
                if (v >= 20000 && v <= 80000) {
                    LocalDate d = LocalDate.of(1899, 12, 30).plusDays((long) v);
                    int dom = d.getDayOfMonth();
                    if (dom == 1 || dom == 8 || dom == 15 || dom == 22) {
                        return d;
                    }
                }
            }
        } catch (Exception ignored) {
            // not a week serial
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

    /** 提交报错、导入提示：优先 yyyy/M/d。 */
    static String weekLabel(PpPeriodHeader ph) {
        if (ph == null) {
            return "周列";
        }
        if (ph.periodDate != null) {
            return formatWeekLabel(ph.periodDate);
        }
        if (ph.label != null && !ph.label.isBlank()) {
            LocalDate d = parseWeekLabel(ph.label);
            if (d != null) {
                return formatWeekLabel(d);
            }
            return ph.label.trim();
        }
        return "周列" + ph.colNo;
    }
}
