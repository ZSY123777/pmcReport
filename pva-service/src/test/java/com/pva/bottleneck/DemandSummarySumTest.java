package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DemandSummarySumTest {

    @Test
    void sixMonthFormulaUsesOnlyMonthsFromCurrentMonth() {
        List<DemandSummaryExportLayout.ExportCol> layout = layoutWithSummaryAfterMonths(
                "光学投产-DP", 40, "9月-26", "10月-26", "11月-26", "12月-26", "1月-27", "2月-27", "3月-27");
        DemandSummaryExportLayout.ExportCol summary = summaryCol(layout, true);
        String formula = DemandSummarySum.sixMonthFormula(3, layout, summary, LocalDate.of(2026, 9, 20));
        assertEquals("SUM(AN3,AO3,AP3,AQ3,AR3,AS3)", formula);
    }

    @Test
    void totalFormulaUsesAllMonthColumnsOnly() {
        List<DemandSummaryExportLayout.ExportCol> layout = layoutWithSummaryAfterMonths(
                "光学投产-DP", 40, "9月-26", "10月-26", "11月-26");
        layout = DemandSummaryExportLayout.build(withWeekAfterMonths(layout));
        DemandSummaryExportLayout.ExportCol summary = summaryCol(layout, false);
        String formula = DemandSummarySum.totalFormula(3, layout, summary);
        assertEquals("SUM(AN3,AO3,AP3)", formula);
    }

    @Test
    void totalFormulaSkipsEmbeddedSummaryColumns() {
        List<Map<String, Object>> cols = new ArrayList<Map<String, Object>>();
        cols.add(column(40, "光学投产-DP", "9月-26", "MONTH"));
        cols.add(column(41, "光学投产-DP", "10月-26", "MONTH"));
        cols.add(column(42, "光学投产-DP", "六个月总需求", "SKIP"));
        cols.add(column(43, "光学投产-DP", "总需求", "SKIP"));
        cols.add(column(44, "光学投产-DP", "11月-26", "MONTH"));
        List<DemandSummaryExportLayout.ExportCol> layout = DemandSummaryExportLayout.build(cols);
        DemandSummaryExportLayout.ExportCol summary = summaryCol(layout, false);
        String formula = DemandSummarySum.totalFormula(3, layout, summary);
        assertEquals("SUM(AN3,AO3)", formula);
    }

    @Test
    void totalFormulaRespectsPeriodGroup() {
        List<Map<String, Object>> cols = new ArrayList<Map<String, Object>>();
        cols.add(column(40, "光学投产-DP", "9月-26", "MONTH"));
        cols.add(column(41, "光学投产-DP", "10月-26", "MONTH"));
        cols.add(column(42, "光学投产-DP", "总需求", "SKIP"));
        cols.add(column(43, "瓶颈分配-物料", "9月-26", "MONTH"));
        cols.add(column(44, "瓶颈分配-物料", "10月-26", "MONTH"));
        cols.add(column(45, "瓶颈分配-物料", "总需求", "SKIP"));
        List<DemandSummaryExportLayout.ExportCol> layout = DemandSummaryExportLayout.build(cols);
        DemandSummaryExportLayout.ExportCol opticalTotal = summaryCol(layout, "光学投产-DP", false);
        DemandSummaryExportLayout.ExportCol bnTotal = summaryCol(layout, "瓶颈分配-物料", false);
        assertEquals("SUM(AN3,AO3)", DemandSummarySum.totalFormula(3, layout, opticalTotal));
        assertEquals("SUM(AQ3,AR3)", DemandSummarySum.totalFormula(3, layout, bnTotal));
    }

    private static List<DemandSummaryExportLayout.ExportCol> layoutWithSummaryAfterMonths(
            String group, int startCol, String... labels) {
        List<Map<String, Object>> cols = new ArrayList<Map<String, Object>>();
        int col = startCol;
        for (String label : labels) {
            cols.add(column(col++, group, label, "MONTH"));
        }
        cols.add(column(col++, group, "六个月总需求", "SKIP"));
        cols.add(column(col, group, "总需求", "SKIP"));
        return DemandSummaryExportLayout.build(cols);
    }

    private static DemandSummaryExportLayout.ExportCol summaryCol(
            List<DemandSummaryExportLayout.ExportCol> layout, boolean sixMonth) {
        for (DemandSummaryExportLayout.ExportCol ec : layout) {
            if (sixMonth && ec.sixMonthTotal) {
                return ec;
            }
            if (!sixMonth && ec.totalDemand) {
                return ec;
            }
        }
        throw new IllegalStateException("summary column not found");
    }

    private static DemandSummaryExportLayout.ExportCol summaryCol(
            List<DemandSummaryExportLayout.ExportCol> layout, String group, boolean sixMonth) {
        for (DemandSummaryExportLayout.ExportCol ec : layout) {
            if (!group.equals(ec.group)) {
                continue;
            }
            if (sixMonth && ec.sixMonthTotal) {
                return ec;
            }
            if (!sixMonth && ec.totalDemand) {
                return ec;
            }
        }
        throw new IllegalStateException("summary column not found: " + group);
    }

    private static List<Map<String, Object>> withWeekAfterMonths(
            List<DemandSummaryExportLayout.ExportCol> monthLayout) {
        List<Map<String, Object>> cols = new ArrayList<Map<String, Object>>();
        for (DemandSummaryExportLayout.ExportCol ec : monthLayout) {
            cols.add(column(ec.sourceCol, ec.group, ec.label, ec.kind));
        }
        int weekCol = monthLayout.get(monthLayout.size() - 1).sourceCol + 1;
        cols.add(column(weekCol, monthLayout.get(0).group, "9/1`9/7", "WEEK"));
        return cols;
    }

    private static Map<String, Object> column(int colNo, String group, String label, String kind) {
        Map<String, Object> col = new HashMap<String, Object>();
        col.put("PeriodColNo", colNo);
        col.put("PeriodGroup", group);
        col.put("PeriodLabel", label);
        col.put("ColKind", kind);
        return col;
    }
}
