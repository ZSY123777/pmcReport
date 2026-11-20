package com.pva.bottleneck;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

/** RD总需求 Sheet 列布局：需求汇总导出版式或 legacy {@link BnSheetLayout.RdDemand}。 */
final class BnRdDemandSheetLayout {

    final boolean demandSummaryFormat;
    final int groupRow;
    final int headerRow;
    final int dataStartRow;
    final int modelCol;
    final int pnCol;
    /** 报废率列；需求汇总版式取 ScrapRate 固定列，legacy 取 {@link BnSourceCols#RD_SCRAP}。 */
    final int scrapCol;
  /** 需求汇总版式「需求用量」列；legacy 用 BOM 用量列。 */
    final int demandUsageCol;
    final int rdEndRow;
    final int firstPeriodCol;
    final int lastPeriodCol;

    private BnRdDemandSheetLayout(boolean demandSummaryFormat, int groupRow, int headerRow, int dataStartRow,
                                  int modelCol, int pnCol, int scrapCol, int demandUsageCol, int rdEndRow,
                                  int firstPeriodCol, int lastPeriodCol) {
        this.demandSummaryFormat = demandSummaryFormat;
        this.groupRow = groupRow;
        this.headerRow = headerRow;
        this.dataStartRow = dataStartRow;
        this.modelCol = modelCol;
        this.pnCol = pnCol;
        this.scrapCol = scrapCol;
        this.demandUsageCol = demandUsageCol;
        this.rdEndRow = rdEndRow;
        this.firstPeriodCol = firstPeriodCol;
        this.lastPeriodCol = lastPeriodCol;
    }

    static BnRdDemandSheetLayout load(JdbcTemplate jdbc, String uploadUser) {
        if (!demandSummaryMetaReady(jdbc)) {
            return legacy(jdbc, uploadUser);
        }
        int modelCol = fixedColNo(jdbc, "ModelName");
        int pnCol = fixedColNo(jdbc, "BomMaterialNo");
        if (modelCol <= 0 || pnCol <= 0) {
            return legacy(jdbc, uploadUser);
        }
        int scrapCol = fixedColNo(jdbc, "ScrapRate");
        if (scrapCol <= 0) {
            scrapCol = BnSourceCols.RD_SCRAP;
        }
        int demandUsageCol = fixedColNo(jdbc, "DemandUsage");
        int rowCount = countDemandSummaryRdRows(jdbc, uploadUser);
        int rdEnd = rowCount <= 0
                ? DemandSummaryLayout.DATA_START_ROW
                : DemandSummaryLayout.DATA_START_ROW + rowCount - 1;
        int lastPeriod = lastPeriodExportCol(jdbc);
        return new BnRdDemandSheetLayout(true,
                DemandSummaryLayout.GROUP_ROW,
                DemandSummaryLayout.HEADER_ROW,
                DemandSummaryLayout.DATA_START_ROW,
                modelCol, pnCol, scrapCol, demandUsageCol, rdEnd,
                DemandSummaryLayout.FIRST_PERIOD_COL,
                Math.max(lastPeriod, DemandSummaryLayout.FIRST_PERIOD_COL));
    }

    static BnRdDemandSheetLayout demandSummarySample() {
        return new BnRdDemandSheetLayout(true, DemandSummaryLayout.GROUP_ROW, DemandSummaryLayout.HEADER_ROW,
                DemandSummaryLayout.DATA_START_ROW, 6, 12, 17, 25, 100, DemandSummaryLayout.FIRST_PERIOD_COL, 80);
    }

    static BnRdDemandSheetLayout legacy(JdbcTemplate jdbc, String uploadUser) {
        int rd = jdbc == null
                ? BnSourceCols.RD_DATA_START
                : countTableRows(jdbc, uploadUser, "BN_RdDemand", BnSourceCols.RD_DATA_START);
        return new BnRdDemandSheetLayout(false,
                1,
                BnSheetLayout.RdDemand.HEADER_ROW,
                BnSourceCols.RD_DATA_START,
                BnSourceCols.RD_MODEL,
                BnSourceCols.RD_PN,
                BnSourceCols.RD_SCRAP,
                0,
                rd,
                BnSourceCols.RD_WEEK_START,
                Math.max(BnSourceCols.RD_WEEK_START + 24, BnSheetLayout.RdDemand.MAX_PERIOD_COL));
    }

    private static boolean demandSummaryMetaReady(JdbcTemplate jdbc) {
        try {
            Integer n = jdbc.queryForObject(
                    "SELECT COUNT(1) FROM dbo.BN_DemandSummary_Column WHERE ColKind IS NOT NULL", Integer.class);
            return n != null && n > 0;
        } catch (Exception ex) {
            return false;
        }
    }

    private static int fixedColNo(JdbcTemplate jdbc, String fieldKey) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT PeriodColNo FROM dbo.BN_DemandSummary_Column WHERE ColKind='FIXED' AND PeriodGroup=?",
                fieldKey);
        if (rows.isEmpty()) {
            return 0;
        }
        Object col = rows.get(0).get("PeriodColNo");
        return col == null ? 0 : ((Number) col).intValue();
    }

    private static int lastPeriodExportCol(JdbcTemplate jdbc) {
        Integer max = jdbc.queryForObject(
                "SELECT MAX(PeriodColNo) FROM dbo.BN_DemandSummary_Column WHERE ColKind<>'FIXED'", Integer.class);
        return max == null ? DemandSummaryLayout.FIRST_PERIOD_COL : max;
    }

    private static int countDemandSummaryRdRows(JdbcTemplate jdbc, String uploadUser) {
        try {
            Integer n = jdbc.queryForObject("SELECT COUNT(DISTINCT RowNo) FROM dbo.BN_DemandSummary", Integer.class);
            return n == null ? 0 : n;
        } catch (Exception ex) {
            return 0;
        }
    }

    private static int countTableRows(JdbcTemplate jdbc, String uploadUser, String table, int dataStart) {
        Integer n = jdbc.queryForObject(
                "SELECT COUNT(1) FROM dbo." + table + " WHERE " + BnUserDataScope.userWhere(jdbc),
                Integer.class, BnUserDataScope.bindUser(jdbc, uploadUser));
        int count = n == null ? 0 : n;
        if (count <= 0) {
            return dataStart;
        }
        return dataStart + count - 1;
    }
}
