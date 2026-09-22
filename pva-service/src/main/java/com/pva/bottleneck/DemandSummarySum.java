package com.pva.bottleneck;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** 需求汇总：六个月总需求 / 总需求（仅汇总本分配类型、且位于汇总列之前的月列）。 */
public final class DemandSummarySum {

    private DemandSummarySum() {
    }

    public static String sixMonthFormula(int layoutRow, List<DemandSummaryExportLayout.ExportCol> layout,
                                         DemandSummaryExportLayout.ExportCol summaryCol) {
        return sixMonthFormula(layoutRow, layout, summaryCol, LocalDate.now());
    }

    public static String sixMonthFormula(int layoutRow, List<DemandSummaryExportLayout.ExportCol> layout,
                                         DemandSummaryExportLayout.ExportCol summaryCol, LocalDate today) {
        List<DemandSummaryExportLayout.ExportCol> months = monthColsForSummary(layout, summaryCol);
        if (months.isEmpty()) {
            return "0";
        }
        LocalDate anchor = today.withDayOfMonth(1);
        int startIdx = -1;
        for (int i = 0; i < months.size(); i++) {
            LocalDate month = BnPeriodUtil.parseStoredMonthLabel(months.get(i).label);
            if (month != null && !month.isBefore(anchor)) {
                startIdx = i;
                break;
            }
        }
        if (startIdx < 0) {
            startIdx = 0;
        }
        int endIdx = Math.min(startIdx + 5, months.size() - 1);
        if (endIdx < startIdx) {
            return "0";
        }
        return sumCells(layoutRow, months.subList(startIdx, endIdx + 1));
    }

    public static String totalFormula(int layoutRow, List<DemandSummaryExportLayout.ExportCol> layout,
                                      DemandSummaryExportLayout.ExportCol summaryCol) {
        return sumCells(layoutRow, monthColsForSummary(layout, summaryCol));
    }

    /**
     * 逐列引用求和，避免月列中间夹有六个月/总需求等 SKIP 列时 SUM(A:Z) 把公式格算进去造成循环引用。
     */
    static String sumCells(int layoutRow, List<DemandSummaryExportLayout.ExportCol> cols) {
        if (cols.isEmpty()) {
            return "0";
        }
        if (cols.size() == 1) {
            return BnExcelRef.addr(cols.get(0).exportCol, layoutRow);
        }
        StringBuilder sb = new StringBuilder("SUM(");
        for (int i = 0; i < cols.size(); i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(BnExcelRef.addr(cols.get(i).exportCol, layoutRow));
        }
        sb.append(')');
        return sb.toString();
    }

    private static List<DemandSummaryExportLayout.ExportCol> monthColsForSummary(
            List<DemandSummaryExportLayout.ExportCol> layout, DemandSummaryExportLayout.ExportCol summaryCol) {
        List<DemandSummaryExportLayout.ExportCol> months = new ArrayList<>();
        String group = summaryCol.group == null ? "" : summaryCol.group.trim();
        for (DemandSummaryExportLayout.ExportCol col : layout) {
            if (!"MONTH".equals(col.kind)) {
                continue;
            }
            if (col.exportCol >= summaryCol.exportCol) {
                continue;
            }
            if (!group.isEmpty() && !group.equals(col.group)) {
                continue;
            }
            months.add(col);
        }
        return months;
    }
}
