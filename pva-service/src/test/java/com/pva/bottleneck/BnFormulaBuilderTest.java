package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnFormulaBuilderTest {

    @Test
    void matLookupUsesIndexMatch() {
        BnExportContext ctx = stubContext();
        String f = BnFormulaBuilder.matLookup(ctx, BnSourceCols.MAT_BUY, "$I$5", "\"\"");
        assertTrue(f.contains("INDEX"), f);
        assertTrue(f.contains("MATCH"), f);
        assertTrue(f.contains("物料主数据"), f);
        assertTrue(f.contains("$I$5"), f);
    }

    @Test
    void mainWeekQtyReferencesPlanRowAndQty() {
        String f = BnFormulaBuilder.mainWeekQty(3, 5, 19);
        assertTrue(f.contains("$S$3"), f);
        assertTrue(f.contains(BnExcelRef.addrAbs(BnOutLayout.COL_QTY, 5)), f);
    }

    @Test
    void modelSheetQtyAlignsWithSummaryForNonPcba() {
        BnExportContext ctx = stubContext();
        String coc = BnFormulaBuilder.bomQtySumForProcess(ctx, "$Q$5", "COC", "$I$5");
        assertTrue(coc.contains("SUMIFS"), coc);
        assertFalse(coc.contains("\"COC\""), "非 PCBA 与汇总一样不按制程精确过滤: " + coc);
        String pcba = BnFormulaBuilder.bomQtySumForProcess(ctx, "$Q$5", "PCBA", "$I$5");
        assertTrue(pcba.contains("504-*"), pcba);
        String summary = BnFormulaBuilder.bomQtySum(ctx, "$Q$5", "COC", "$I$5");
        assertFalse(summary.contains("\"COC\""), summary);
        assertEquals(summary, coc);
    }

    @Test
    void stockAllFactoriesUsesLetAndPlantArray() {
        BnExportContext ctx = stubContext();
        String f = BnFormulaBuilder.stockAllFactories(ctx, BnSourceCols.STK_RD_OPR, "$I$5", "$Q$5", "PCBA");
        assertTrue(f.startsWith("LET("), f);
        assertTrue(f.contains("{\"1000\",\"2000\",\"5000\"}"), f);
        assertTrue(f.contains("plants"), f);
        assertTrue(f.contains("rd+mfg"), f);
        // flag 经 LET 只算一次；三列区域引用会各带一次表名
        int bomHits = f.split(java.util.regex.Pattern.quote("BOM清单"), -1).length - 1;
        assertTrue(bomHits <= 3, "BOM 表名引用应≤3: " + f);
        assertTrue(f.contains("MATCH(1,"), f);
    }

    @Test
    void stockOpoTotalUsesPlantArraySum() {
        BnExportContext ctx = stubContext();
        String f = BnFormulaBuilder.stockOpoTotalByPn(ctx, "$I$5");
        assertTrue(f.contains("SUM(IFERROR(SUMIFS"), f);
        assertTrue(f.contains("{\"1000\",\"2000\",\"5000\"}"), f);
        assertTrue(f.contains("\"RD\""), f);
    }

    @Test
    void rdStockFactorySumsPlantStockMinusBlocked() {
        BnExportContext ctx = stubContext();
        String f = BnFormulaBuilder.rdStockFactory(ctx, "$H$5", BnOutLayout.STK_FAC_1000);
        assertTrue(f.contains("SUMIFS"), f);
        assertTrue(f.contains("\"1000\""), f);
        assertTrue(f.contains("库存禁用"), f);
        assertTrue(f.contains("库存禁用!$T$2:$T$10000,\"RD\""), f);
        assertTrue(f.contains("-"), f);
        String summary = BnFormulaBuilder.summaryStockQty(ctx, "$D$8");
        assertTrue(summary.contains("库存禁用"), summary);
        assertFalse(summary.contains("库存禁用!$T$"), summary);
    }

    @Test
    void crossSheetCellMatchesStandardPattern() {
        String f = BnFormulaBuilder.crossSheetCell("'PCIe Gen1'", 19, 13);
        assertTrue(f.contains("'PCIe Gen1'!S13"), f);
        assertTrue(f.contains("IFERROR"), f);
    }

    @Test
    void totalDemandAppliesScrapNotBomQty() {
        String f = BnSummaryFormulaBuilder.totalDemandWeek(8, 121, 124, 22);
        assertTrue(f.contains("SUMPRODUCT"), f);
        assertTrue(f.contains("V8:V121"), f);
        assertTrue(f.contains("P8:P121"), "must apply (1+超领): " + f);
        assertTrue(f.contains("*(1+"), f);
        assertTrue(!f.contains("O8:O121"), "周量已含用量，不应再乘用量列: " + f);
    }

    @Test
    void sumOtherModelWeeksAppliesScrapNotBomQty() {
        String f = BnSummaryFormulaBuilder.sumOtherModelWeeks(20, 12, 2, true);
        assertTrue(f.contains("SUMPRODUCT"), f);
        assertTrue(f.contains("分配前"), f);
        assertTrue(f.contains("T12:T15"), f);
        assertTrue(f.contains("*(1+"), f);
        assertTrue(!f.contains("*O12:O15"), f);
    }

    @Test
    void totalGapWeekIsCumulative() {
        int totalBefore = 20;
        int totalAfter = 21;
        int arrival = 22;
        String f = BnSummaryFormulaBuilder.totalGapWeek(8, 9, totalBefore, totalAfter, arrival, 24, true);
        assertTrue(f.contains("$T$" + totalBefore + ":$X$" + totalBefore), f);
        assertTrue(f.contains("$T$" + arrival + ":$X$" + arrival), f);
        assertTrue(!f.contains("$T$" + totalAfter + ":$X$" + totalAfter), f);
        assertTrue(!f.contains("$T$" + totalAfter + ":$X$" + arrival), "must not use 2-row rectangle sum: " + f);
        assertTrue(!f.contains("$X$9"), "must not use single-column sum: " + f);
    }

    @Test
    void altGroupTotalGapSumsInventoryColumnInBlock() {
        String iCol = BnExcelRef.colLetter(BnSummaryLayout.COL_STK);
        String f = BnSummaryFormulaBuilder.totalGapWeek(8, 9, 20, 21, 22, 24, true, true, 128);
        assertTrue(f.contains("SUM($" + iCol + "8:$" + iCol + "128)"), f);
        assertTrue(!f.contains("N($" + iCol), f);
    }

    @Test
    void weekCumDaysUsesLetAndHdrRow() {
        String f = BnFormulaBuilder.weekCumDaysUniversalRow(
                BnSummaryLayout.COL_WEEK_START, BnSummaryLayout.ROW_HDR, BnSummaryLayout.ROW_DAYS);
        assertTrue(f.contains("LET("), f);
        assertTrue(f.contains("INDEX($7:$7,COLUMN())"), f);
        assertTrue(f.contains("ISNUMBER(raw)"), f);
        assertTrue(f.contains("DAY(EOMONTH(raw,0))"), f);
        assertTrue(f.contains("FIND(CHAR(96),h)"), f);
        assertFalse(f.contains("LEN(TRIM(raw))"), f);
        assertTrue(f.contains("COLUMN()=" + BnSummaryLayout.COL_WEEK_START), f);
        assertTrue(f.contains("p+d"), f);
    }

    private static BnExportContext stubContext() {
        BnExportBounds bounds = new BnExportBounds(100, 80, 200, 150, 60, 40);
        return BnExportContext.load(new org.springframework.jdbc.core.JdbcTemplate() {
            @Override
            public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
                return requiredType.cast(Integer.valueOf(10));
            }

            @Override
            public java.util.List<java.util.Map<String, Object>> queryForList(String sql, Object... args) {
                return java.util.List.of();
            }
        }, "tester");
    }
}
