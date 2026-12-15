package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnFormulaBuilderTest {

    @Test
    void matLookupUsesIndexMatch() {
        BnExportContext ctx = BnFormulaBuilderTestSupport.stubContext();
        String f = BnFormulaBuilder.matLookup(ctx, BnSourceCols.MAT_BUY, "$I$5", "\"\"");
        assertTrue(f.contains("INDEX"), f);
        assertTrue(f.contains("MATCH"), f);
        assertTrue(f.contains("物料主数据"), f);
        assertTrue(f.contains("$I$5"), f);
    }

    @Test
    void mainWeekQtyReferencesPlanRowAndQty() {
        // mainWeekQty(组头行, 用量行, 超领行, 输出列)
        String f = BnFormulaBuilder.mainWeekQty(3, 5, 5, 19);
        // 组头列不锁（S$3），行锁
        assertTrue(f.contains("S$3"), f);
        assertFalse(f.contains("$S$3"), "组头引用不应锁列: " + f);
        // 用量锁列不锁行（$V5）：整块复制到别的行时引用要跟着平移
        String qtyRef = "$" + BnExcelRef.colLetter(BnOutLayout.COL_QTY) + "5";
        assertTrue(f.contains(qtyRef), f);
        assertFalse(f.contains("$" + BnExcelRef.colLetter(BnOutLayout.COL_QTY) + "$5"),
                "用量行不应锁死，否则整块复制后仍指向原行: " + f);
    }

    /**
     * 分机种机型行周需求：{@code AK$3*$V6} —— 组头 × 用量，<b>不乘超领</b>，也不跨表取数。
     */
    @Test
    void mainWeekQtyNoOverIsHeaderTimesQtyOnly() {
        // mainWeekQtyNoOver(组头行, 用量行, 输出列)：列 37 = AK
        String f = BnFormulaBuilder.mainWeekQtyNoOver(3, 6, 37);
        String expected = "AK$3*$" + BnExcelRef.colLetter(BnOutLayout.COL_QTY) + "6";
        assertEquals(expected, f);

        // 不得乘超领，也不得出现任何跨表引用
        assertFalse(f.contains("(1+N("), "机型行不应乘超领: " + f);
        assertFalse(f.contains("RD总需求"), "机型行不应跨表取数: " + f);
        assertFalse(f.contains("SUMIFS"), "机型行应是简单乘法: " + f);
        assertEquals(1, f.chars().filter(ch -> ch == '*').count(), "应当只有一次乘法: " + f);
        // 组头锁行不锁列、用量锁列不锁行
        assertTrue(f.contains("AK$3"), f);
        assertFalse(f.contains("$AK$3"), f);
        assertTrue(f.contains("$" + BnExcelRef.colLetter(BnOutLayout.COL_QTY) + "6"), f);
    }

    @Test
    void modelSheetQtyAlignsWithSummaryForNonPcba() {
        BnExportContext ctx = BnFormulaBuilderTestSupport.stubContext();
        String coc = BnFormulaBuilder.bomQtySumForProcess(ctx, "$Q$5", "COC", "$I$5");
        assertTrue(coc.contains("SUMIFS"), coc);
        assertFalse(coc.contains("\"COC\""), "非 PCBA 与汇总一样不按制程精确过滤: " + coc);
        String pcba = BnFormulaBuilder.bomQtySumForProcess(ctx, "$Q$5", "PCBA", "$I$5");
        assertTrue(pcba.contains("504-*"), pcba);
        // BOM 的制程列可能写 504-xxxx，也可能写字面 PCBA，两种都要计入用量
        assertTrue(pcba.contains("\"PCBA\""), "PCBA 段也要认字面 PCBA: " + pcba);
        String summary = BnFormulaBuilder.bomQtySum(ctx, "$Q$5", "COC", "$I$5");
        assertFalse(summary.contains("\"COC\""), summary);
        assertEquals(summary, coc);
    }

    @Test
    void stockAllFactoriesUsesLetAndPlantArray() {
        BnExportContext ctx = BnFormulaBuilderTestSupport.stubContext();
        String f = BnFormulaBuilder.stockAllFactories(ctx, BnSourceCols.STK_RD_OPR, "$I$5", "$Q$5", "PCBA");
        assertTrue(f.startsWith("LET("), f);
        assertTrue(f.contains("\"1000\""), f);
        assertTrue(f.contains("\"5001\""), f);
        assertTrue(f.contains("plants"), f);
        assertTrue(f.contains("rd+mfg"), f);
        // flag 经 LET 只算一次；三列区域引用会各带一次表名
        int bomHits = f.split(java.util.regex.Pattern.quote("BOM清单"), -1).length - 1;
        assertTrue(bomHits <= 3, "BOM 表名引用应≤3: " + f);
        assertTrue(f.contains("MATCH(1,"), f);
    }

    @Test
    void stockOpoTotalUsesPlantArraySum() {
        BnExportContext ctx = BnFormulaBuilderTestSupport.stubContext();
        String f = BnFormulaBuilder.stockOpoTotalByPn(ctx, "$I$5");
        assertTrue(f.contains("SUM(IFERROR(SUMIFS"), f);
        assertTrue(f.contains("\"1000\""), f);
        assertTrue(f.contains("\"5001\""), f);
        assertTrue(f.contains("\"RD\""), f);
    }

    @Test
    void bomIsDoFlagAnyModelsUsesCountifsAcrossBlockModels() {
        BnExportContext ctx = BnFormulaBuilderTestSupport.stubContext();
        String f = BnFormulaBuilder.bomIsDoFlagAnyModels(ctx, java.util.List.of("$T$9", "$T$10"), "$K$9");
        // 用标量 COUNTIFS 通配匹配替代 SUMPRODUCT+SEARCH 数组扫描（BOM 上万行时快一个量级）
        assertTrue(f.contains("COUNTIFS"), f);
        assertFalse(f.contains("SUMPRODUCT"), "不应再用数组乘积: " + f);
        assertTrue(f.contains("$T$9") && f.contains("$T$10"), f);
        assertTrue(f.contains("\"*\"&$T$9&\"*\""), "机种应做通配匹配: " + f);
        assertEquals(2, f.split("COUNTIFS", -1).length - 1, "两个块内机种各一次 COUNTIFS: " + f);
    }

    @Test
    void mfgStockPlantsShowsQtyWithoutDoGate() {
        BnExportContext ctx = BnFormulaBuilderTestSupport.stubContext();
        String display = BnFormulaBuilder.mfgStockPlants(ctx, "$K$9",
                java.util.List.of("$T$9", "$T$10"), "5000", BnOutLayout.MFG_STK_PLANTS_5000);
        assertTrue(display.contains("MFG"), display);
        assertFalse(display.startsWith("LET("), display);
        String gap = BnFormulaBuilder.mfgStockForGap(ctx, "$K$9",
                java.util.List.of("$T$9", "$T$10"), "5000");
        assertTrue(gap.startsWith("LET("), gap);
        assertTrue(gap.contains("flag"), gap);
    }

    @Test
    void rdStockFactorySumsPlantStockMinusBlocked() {
        BnExportContext ctx = BnFormulaBuilderTestSupport.stubContext();
        String f = BnFormulaBuilder.rdStockFactory(ctx, "$H$5", BnOutLayout.STK_FAC_1000);
        assertTrue(f.contains("SUMIFS"), f);
        assertTrue(f.contains("\"1000\""), f);
        assertTrue(f.contains("库存禁用"), f);
        assertTrue(f.contains("库存禁用!$T$2:$T$"), f);
        assertFalse(f.contains("$10000"), f);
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
        assertTrue(f.contains("(S8:S121=S124)"), f);
        assertTrue(!f.contains("P8:P121"), "周量已含用量与超领，总需求不再乘 P 列: " + f);
        assertTrue(!f.contains("*(1+"), "总需求不再乘 (1+超领): " + f);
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

}
