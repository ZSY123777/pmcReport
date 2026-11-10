package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Sheet;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 投产明细：周日期与 Excel 列号一一对应（导入读格、导出落格/批注共用）。 */
final class PpDetailWeekColumns {

    private PpDetailWeekColumns() {
    }

    /**
     * 与 {@link PpPeriodHeader#listImportWeeks(org.apache.poi.ss.usermodel.Sheet, int, int)} 同源，
     * 避免从第 0 列扫表头或「先遇到」的重复日期把批注挂错周列。
     */
    static Map<LocalDate, Integer> dateToColumnMap(Sheet sheet, PpSheetLayout layout, int headerRow1) {
        Map<LocalDate, Integer> out = new LinkedHashMap<>();
        if (sheet == null || layout == null) {
            return out;
        }
        List<PpPeriodHeader> weeks = PpPeriodHeader.listImportWeeks(sheet, headerRow1, layout.itemCol + 1);
        for (PpPeriodHeader ph : weeks) {
            if (ph != null && ph.periodDate != null) {
                out.put(ph.periodDate, ph.colNo);
            }
        }
        return out;
    }

    /** 总结/库内日期与明细表头列对齐（含 M/D 与 yyyy/M/d 混用）。 */
    static int columnForWeekDate(LocalDate weekDate, Map<LocalDate, Integer> dateToCol,
                                 PpVersionPeriodLayout.Context periodLayout) {
        if (weekDate == null) {
            return -1;
        }
        if (dateToCol != null) {
            Integer exact = dateToCol.get(weekDate);
            if (exact != null && exact > 0) {
                return exact;
            }
            Integer loose = PpSummaryFormulas.matchDetailWeekColumn(weekDate, dateToCol);
            if (loose != null && loose > 0) {
                return loose;
            }
        }
        if (periodLayout != null) {
            return periodLayout.resolveWeekColNo(weekDate);
        }
        return -1;
    }
}
