package com.pva.service;

import java.util.List;

/** 原材料 / 成品&半成品 / WIP 页入库行（Title + ProjectName + ValueAmt/ValueText）。 */
final class QuarterlyReportStockRows {

    private QuarterlyReportStockRows() {}

    static void rawSummaryQ1(
            List<QuarterlyReportSummaryQ1Rows.Line> rows,
            String page,
            String projectName,
            String valueText,
            Long valueAmt,
            int sortNo) {
        rows.add(new QuarterlyReportSummaryQ1Rows.Line(
                page, "汇总", valueText, null, projectName, null, sortNo, valueAmt));
    }

    static void rawDetailQ1(
            List<QuarterlyReportSummaryQ1Rows.Line> rows,
            String page,
            String blockTitle,
            String project,
            long valueAmt,
            String reason,
            int sortNo) {
        rows.add(new QuarterlyReportSummaryQ1Rows.Line(
                page, blockTitle, null, reason, project, null, sortNo, valueAmt));
    }

    static void fgSummaryQ1(
            List<QuarterlyReportSummaryQ1Rows.Line> rows,
            String page,
            String projectName,
            String valueText,
            Long valueAmt,
            int sortNo) {
        rows.add(new QuarterlyReportSummaryQ1Rows.Line(
                page, "汇总", valueText, null, projectName, null, sortNo, valueAmt));
    }

    static void fgDetailQ1(
            List<QuarterlyReportSummaryQ1Rows.Line> rows,
            String page,
            String block,
            String project,
            String semi,
            String fin,
            String total,
            String reason,
            int sortNo) {
        String valueText = "半成品:" + semi + ";成品:" + fin + ";合计:" + total;
        long totalAmt = parseLongSafe(total);
        rows.add(new QuarterlyReportSummaryQ1Rows.Line(
                page, block, valueText, reason, project, null, sortNo, totalAmt));
    }

    static void wipSummaryQ1(
            List<QuarterlyReportSummaryQ1Rows.Line> rows, String page, String label, long wan, int sortNo) {
        rows.add(new QuarterlyReportSummaryQ1Rows.Line(page, "汇总", null, null, label, null, sortNo, wan));
    }

    static void wipBarQ1(
            List<QuarterlyReportSummaryQ1Rows.Line> rows,
            String page,
            String blockTitle,
            String project,
            long valueAmt,
            int sortNo) {
        rows.add(new QuarterlyReportSummaryQ1Rows.Line(
                page, blockTitle, null, null, project, null, sortNo, valueAmt));
    }

    static void rawSummaryQ2(
            List<QuarterlyReportSummaryQ2Rows.Line> rows,
            String page,
            String projectName,
            String valueText,
            Long valueAmt,
            int sortNo) {
        rows.add(new QuarterlyReportSummaryQ2Rows.Line(
                page, "汇总", valueText, null, projectName, null, sortNo, valueAmt));
    }

    static void rawDetailQ2(
            List<QuarterlyReportSummaryQ2Rows.Line> rows,
            String page,
            String blockTitle,
            String project,
            long valueAmt,
            String reason,
            int sortNo) {
        rows.add(new QuarterlyReportSummaryQ2Rows.Line(
                page, blockTitle, null, reason, project, null, sortNo, valueAmt));
    }

    static void fgSummaryQ2(
            List<QuarterlyReportSummaryQ2Rows.Line> rows,
            String page,
            String projectName,
            String valueText,
            Long valueAmt,
            int sortNo) {
        rows.add(new QuarterlyReportSummaryQ2Rows.Line(
                page, "汇总", valueText, null, projectName, null, sortNo, valueAmt));
    }

    static void fgDetailQ2(
            List<QuarterlyReportSummaryQ2Rows.Line> rows,
            String page,
            String block,
            String project,
            String semi,
            String fin,
            String total,
            String reason,
            int sortNo) {
        String valueText = "半成品:" + semi + ";成品:" + fin + ";合计:" + total;
        long totalAmt = parseLongSafe(total);
        rows.add(new QuarterlyReportSummaryQ2Rows.Line(
                page, block, valueText, reason, project, null, sortNo, totalAmt));
    }

    static void wipSummaryQ2(
            List<QuarterlyReportSummaryQ2Rows.Line> rows, String page, String label, long wan, int sortNo) {
        rows.add(new QuarterlyReportSummaryQ2Rows.Line(page, "汇总", null, null, label, null, sortNo, wan));
    }

    static void wipBarQ2(
            List<QuarterlyReportSummaryQ2Rows.Line> rows,
            String page,
            String blockTitle,
            String project,
            long valueAmt,
            int sortNo) {
        rows.add(new QuarterlyReportSummaryQ2Rows.Line(
                page, blockTitle, null, null, project, null, sortNo, valueAmt));
    }

    private static long parseLongSafe(String s) {
        if (s == null || s.isEmpty() || "-".equals(s.trim())) {
            return 0L;
        }
        try {
            return Math.round(Double.parseDouble(s.replace(",", "").trim()));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }
}
