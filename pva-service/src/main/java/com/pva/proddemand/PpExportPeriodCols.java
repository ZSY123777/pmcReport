package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 导出周列按表头日期对齐：库里 PeriodDate 对模版日期列，不用 PeriodColNo 硬写，
 * 避免模版多/少周列时整表错两周。
 */
final class PpExportPeriodCols {

    private PpExportPeriodCols() {
    }

    static Map<LocalDate, Integer> fromPoi(Sheet sheet, int headerRow1, int fromCol1) {
        Map<LocalDate, Integer> out = new LinkedHashMap<>();
        if (sheet == null) {
            return out;
        }
        Row header = sheet.getRow(headerRow1 - 1);
        Row band = headerRow1 > 2 ? sheet.getRow(0) : null;
        if (header == null) {
            return out;
        }
        int last = Math.max(header.getLastCellNum(), band == null ? 0 : band.getLastCellNum());
        last = Math.min(last, 220);
        for (int c = Math.max(0, fromCol1 - 1); c < last; c++) {
            LocalDate date = weekDate(header, band, c);
            if (date == null || !isWeekAnchor(date)) {
                continue;
            }
            out.putIfAbsent(date, c + 1);
        }
        return out;
    }

    static int excelCol(Map<LocalDate, Integer> dateCols, LocalDate date, int periodColNo) {
        if (date != null && dateCols != null) {
            Integer col = dateCols.get(date);
            if (col != null) {
                return col;
            }
        }
        return periodColNo;
    }

    static boolean isWeekAnchor(LocalDate date) {
        if (date == null) {
            return false;
        }
        int d = date.getDayOfMonth();
        return d == 1 || d == 8 || d == 15 || d == 22;
    }

    private static LocalDate weekDate(Row header, Row band, int col0) {
        PpPeriodHeader ph = PpPeriodHeader.parse(header == null ? null : header.getCell(col0), col0 + 1);
        if (ph != null && PpPeriodHeader.KIND_WEEK.equals(ph.kind) && ph.periodDate != null) {
            return ph.periodDate;
        }
        if (band == null) {
            return null;
        }
        ph = PpPeriodHeader.parse(band.getCell(col0), col0 + 1);
        if (ph != null && PpPeriodHeader.KIND_WEEK.equals(ph.kind) && ph.periodDate != null) {
            return ph.periodDate;
        }
        return null;
    }
}
