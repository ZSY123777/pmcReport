package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 按版本年份改写已有周列表头。列位置跟模版走（明细首周在 Item / Total 之后），
 * 不按 {@link PpFixedPeriodLayout} 的理论列号覆盖，避免把日期写进 Item 列。
 */
final class PpExportWeekHeaders {

    private PpExportWeekHeaders() {
    }

    static void applyDetail(Sheet sheet, String versionNo) {
        apply(sheet, PpPlanSheetRows.HEADER_ROW_1, versionNo);
    }

    static void applyYield(Sheet sheet, String versionNo) {
        applyYieldHeader(sheet, versionNo);
    }

    private static void applyYieldHeader(Sheet sheet, String versionNo) {
        if (sheet == null || versionNo == null || versionNo.isBlank()) {
            return;
        }
        Row header = sheet.getRow(PpPlanSheetRows.HEADER_ROW_0);
        if (header == null) {
            return;
        }
        int baseYear = PpVersionPeriodLayout.fromVersion(versionNo).baseYear;
        List<Cell> cells = new ArrayList<>();
        List<LocalDate> templateDates = new ArrayList<>();
        int last = Math.min(header.getLastCellNum(), 220);
        for (int c = 0; c < last; c++) {
            Cell cell = header.getCell(c);
            LocalDate d = weekDate(cell);
            if (d == null) {
                continue;
            }
            cells.add(cell);
            templateDates.add(d);
        }
        if (cells.isEmpty()) {
            return;
        }
        List<LocalDate> want = versionWeekDates(versionNo, true);
        List<LocalDate> use = templateDates;
        if (want.size() == cells.size()) {
            use = want;
        } else {
            int templateYear = 0;
            for (LocalDate d : templateDates) {
                if (templateYear == 0 || d.getYear() < templateYear) {
                    templateYear = d.getYear();
                }
            }
            if (templateYear > 0 && templateYear != baseYear) {
                int shift = baseYear - templateYear;
                List<LocalDate> shifted = new ArrayList<>(templateDates.size());
                for (LocalDate d : templateDates) {
                    shifted.add(d.plusYears(shift));
                }
                use = shifted;
            }
        }
        for (int i = 0; i < cells.size(); i++) {
            cells.get(i).setCellValue(Date.from(use.get(i).atStartOfDay(ZoneId.systemDefault()).toInstant()));
        }
        stampFormats(sheet, cells, use, baseYear);
    }

    /**
     * 周列表头按「版本周序列」逐列顺序写入，不再按日期是否锚点猜测位置。
     * 模版列宽/颜色保持不动，只覆盖数值与格式，保证表头与落数用同一套顺序。
     */
    private static void apply(Sheet sheet, int headerRow1, String versionNo) {
        if (sheet == null || versionNo == null || versionNo.isBlank()) {
            return;
        }
        Row header = sheet.getRow(headerRow1 - 1);
        if (header == null) {
            return;
        }
        int baseYear = PpVersionPeriodLayout.fromVersion(versionNo).baseYear;
        List<Cell> cells = new ArrayList<>();
        List<LocalDate> templateDates = new ArrayList<>();
        int last = Math.min(header.getLastCellNum(), 220);
        for (int c = 0; c < last; c++) {
            Cell cell = header.getCell(c);
            LocalDate d = weekDate(cell);
            if (d == null) {
                continue;
            }
            cells.add(cell);
            templateDates.add(d);
        }
        if (cells.isEmpty()) {
            return;
        }
        List<LocalDate> want = versionWeekDates(versionNo, false);
        List<LocalDate> use = templateDates;
        if (want.size() == cells.size()) {
            use = want;
        } else {
            int templateYear = 0;
            for (LocalDate d : templateDates) {
                if (templateYear == 0 || d.getYear() < templateYear) {
                    templateYear = d.getYear();
                }
            }
            if (templateYear > 0 && templateYear != baseYear) {
                int shift = baseYear - templateYear;
                List<LocalDate> shifted = new ArrayList<>(templateDates.size());
                for (LocalDate d : templateDates) {
                    shifted.add(d.plusYears(shift));
                }
                use = shifted;
            }
        }
        for (int i = 0; i < cells.size(); i++) {
            cells.get(i).setCellValue(Date.from(use.get(i).atStartOfDay(ZoneId.systemDefault()).toInstant()));
        }
        stampFormats(sheet, cells, use, baseYear);
    }

    /** 版本周序列（detailPeriodColumns / yieldPeriodColumns 中的 WEEK 列，按顺序）。 */    static List<LocalDate> versionWeekDates(String versionNo, boolean yieldSheet) {
        List<LocalDate> out = new ArrayList<>();
        if (versionNo == null || versionNo.isBlank()) {
            return out;
        }
        PpVersionPeriodLayout.Context ctx = PpVersionPeriodLayout.fromVersion(versionNo);
        List<Map<String, Object>> cols = yieldSheet ? ctx.yieldPeriodColumns() : ctx.detailPeriodColumns();
        for (Map<String, Object> col : cols) {
            if (!PpPeriodHeader.KIND_WEEK.equals(String.valueOf(col.get("kind")))) {
                continue;
            }
            Object raw = col.get("periodDate");
            if (raw == null) {
                continue;
            }
            String s = String.valueOf(raw).trim();
            if (s.length() < 10) {
                continue;
            }
            try {
                out.add(LocalDate.parse(s.substring(0, 10)));
            } catch (RuntimeException ignored) {
                // skip bad date
            }
        }
        return out;
    }

    /** 当年 yyyy/m/d，次年 m/d，与页面表头一致。 */
    private static void stampFormats(Sheet sheet, List<Cell> cells, List<LocalDate> dates, int baseYear) {
        if (cells.isEmpty()) {
            return;
        }
        Workbook wb = sheet.getWorkbook();
        short fullFmt = wb.createDataFormat().getFormat("yyyy/m/d");
        short shortFmt = wb.createDataFormat().getFormat("m/d");
        Map<Short, CellStyle> cache = new HashMap<>();
        for (int i = 0; i < cells.size(); i++) {
            Cell cell = cells.get(i);
            LocalDate d = dates.get(i);
            short want = d.getYear() == baseYear ? fullFmt : shortFmt;
            CellStyle styled = cache.get(want);
            if (styled == null) {
                XSSFCellStyle neu = (XSSFCellStyle) wb.createCellStyle();
                if (cell.getCellStyle() != null) {
                    neu.cloneStyleFrom(cell.getCellStyle());
                }
                neu.setDataFormat(want);
                styled = neu;
                cache.put(want, styled);
            }
            cell.setCellStyle(styled);
        }
    }

    private static LocalDate weekDate(Cell cell) {
        if (cell == null) {
            return null;
        }
        LocalDate parsed = PpPeriodHeader.parseWeekLabel(com.pva.excel.CellValues.rawCellText(cell));
        if (!isAnchor(parsed)) {
            parsed = serialAnchor(cell);
        }
        return isAnchor(parsed) ? parsed : null;
    }

    private static LocalDate serialAnchor(Cell cell) {
        try {
            CellType type = cell.getCellType();
            if (type == CellType.FORMULA) {
                type = cell.getCachedFormulaResultType();
            }
            if (type != CellType.NUMERIC) {
                return null;
            }
            double v = cell.getNumericCellValue();
            if (v < 20000 || v > 80000) {
                return null;
            }
            return LocalDate.of(1899, 12, 30).plusDays((long) v);
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static boolean isAnchor(LocalDate d) {
        if (d == null) {
            return false;
        }
        int dom = d.getDayOfMonth();
        return dom == 1 || dom == 8 || dom == 15 || dom == 22;
    }
}
