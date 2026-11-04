package com.pva.service;

import java.util.List;

/** 研发费用页「项目分布」：每组先 合计，再各项目一行（ValueText=占比，ValueAmt=万元）。 */
final class QuarterlyReportFeeDistRows {

    private QuarterlyReportFeeDistRows() {}

    static void addGroupQ1(
            List<QuarterlyReportSummaryQ1Rows.Line> rows,
            String page,
            String productGroup,
            int top4Pct,
            long groupTotalWan,
            int sortBase,
            String[][] nameAndPct) {
        rows.add(new QuarterlyReportSummaryQ1Rows.Line(
                page, "项目分布", top4Pct + "%", null, "合计", productGroup, sortBase, groupTotalWan));
        int sn = sortBase + 1;
        for (String[] item : nameAndPct) {
            int pct = Integer.parseInt(item[1]);
            long wan = Math.round(groupTotalWan * Math.abs(pct) / 100.0);
            if (pct < 0) {
                wan = -wan;
            }
            rows.add(new QuarterlyReportSummaryQ1Rows.Line(
                    page,
                    "项目分布",
                    Math.abs(pct) + "%",
                    null,
                    item[0],
                    productGroup,
                    sn++,
                    wan));
        }
    }

    static void addGroupQ2(
            List<QuarterlyReportSummaryQ2Rows.Line> rows,
            String page,
            String productGroup,
            int top4Pct,
            long groupTotalWan,
            int sortBase,
            String[][] nameAndPct) {
        rows.add(new QuarterlyReportSummaryQ2Rows.Line(
                page, "项目分布", top4Pct + "%", null, "合计", productGroup, sortBase, groupTotalWan));
        int sn = sortBase + 1;
        for (String[] item : nameAndPct) {
            int pct = Integer.parseInt(item[1]);
            long wan = Math.round(groupTotalWan * Math.abs(pct) / 100.0);
            if (pct < 0) {
                wan = -wan;
            }
            rows.add(new QuarterlyReportSummaryQ2Rows.Line(
                    page,
                    "项目分布",
                    Math.abs(pct) + "%",
                    null,
                    item[0],
                    productGroup,
                    sn++,
                    wan));
        }
    }
}
