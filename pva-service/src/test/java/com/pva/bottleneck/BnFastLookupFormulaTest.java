package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnFastLookupFormulaTest {

    @Test
    void inventoryDerivedUsesVlookupNotIndexMatch() {
        assertEquals("A2&B2", BnLocationOwnerFormulas.auxKey(2));
        assertEquals("A2&F2", BnInventoryExportFormulas.auxKey(2));
        assertEquals("IFERROR(VLOOKUP(A2&F2,库位归属!$D:$F,2,0),\"\")", BnInventoryBlockFormulas.lineSide(2));
        assertEquals("O2+M2", BnInventoryExportFormulas.opoTotal(2));
        // 查找区域必须有界：整列 $D:$F 会让每格扫 104 万行，几万行库存直接把 Excel 卡死
        String line = BnInventoryExportFormulas.lineSide(2, 3372);
        String site = BnInventoryExportFormulas.site(2, 3372);
        assertEquals("IFERROR(VLOOKUP($W2,库位归属!$D$2:$F$3372,2,0),\"\")", line);
        assertEquals("IFERROR(VLOOKUP($W2,库位归属!$D$2:$F$3372,3,0),\"\")", site);
        assertFalse(line.contains("INDEX"));
        assertFalse(line.contains("MATCH"));
        assertFalse(line.contains(":$F,"), "不能是整列引用: " + line);
        assertTrue(balanced(line));
        assertTrue(balanced(site));
    }

    @Test
    void modelDemandFollowsPlanHeaderThenRdHeaders() {
        BnExportContext ctx = BnExportContext.testInstance(new BnExportBounds(30, 20, 400, 1, 1, 40),
                java.util.List.of("9/22`9/30"), BnRdDemandSheetLayout.demandSummarySample());
        String f = BnFormulaBuilder.modelDemandWeek(ctx, null, BnOutLayout.COL_WEEK_START, BnOutLayout.ROW_HDR,
                "$Q4", "$I4", "9/22`9/30");
        // 动态查找 RD 列：按本表表头在 RD 第 1/2 行匹配，不固化列字母
        assertTrue(f.contains("RD总需求!$AA$1:"), f);
        assertTrue(f.contains("RD总需求!$AA$2:"), f);
        assertTrue(f.contains("SUMIFS"), f);
        assertTrue(f.contains("$I4"), f);
        assertTrue(f.contains("$Q4"), f);
        assertTrue(f.contains("LET("), f);
        // 分配类型由本表日期推导，不再引用投产计划第 1 行
        assertFalse(f.contains("投产计划!$G$1"), "不应再用投产计划表头取类型: " + f);
        assertTrue(f.contains("光学投产-DP"), f);
        assertTrue(f.contains("瓶颈分配-物料"), f);
        assertTrue(balanced(f), f);
        assertTrue(f.length() < 8192, "公式不能超长: " + f.length());
        String other = BnFormulaBuilder.modelOtherDemandWeek(ctx, BnOutLayout.COL_WEEK_START, BnOutLayout.ROW_HDR,
                "$Q4", "$I5");
        assertTrue(other.contains("\"<>\"&$Q4"), other);
        assertTrue(balanced(other), other);
        String otherMat = BnFormulaBuilder.modelOtherDemandWeek(ctx, null, BnOutLayout.COL_WEEK_START,
                BnOutLayout.ROW_HDR, "$Q4", "$I5", "9/22`9/30");
        assertTrue(otherMat.contains("SUMIFS"), otherMat);
        assertTrue(balanced(otherMat), otherMat);
        String before = BnFormulaBuilder.summaryDemandWeek(ctx, null, BnSummaryLayout.COL_WEEK_START,
                BnSummaryLayout.ROW_HDR, "$N8", "$D8", BnDemandSummaryValues.GROUP_BN_ALLOC, "9/22`9/30");
        // 汇总表分配前/后是业务固定含义，仍写死类型
        assertTrue(before.contains("\"瓶颈分配-物料\""), before);
        assertTrue(balanced(before), before);
    }

    @Test
    void modelScrapFactorCachesRdLookupWithLet() {
        BnExportContext ctx = BnExportContext.testInstance(new BnExportBounds(30, 20, 400, 1, 1, 40),
                java.util.List.of("W1"), BnRdDemandSheetLayout.demandSummarySample());
        String f = BnSummaryFormulaBuilder.modelScrapFactor(ctx, "$N8", "$D8");
        assertTrue(f.startsWith("LET(rd,"), f);
        assertTrue(f.contains("IF(rd=0,"), f);
        // SEARCH 数组匹配只应出现一次（缓存在 rd 变量），不应在 IF 两侧各写一遍
        int searchCount = 0;
        int from = 0;
        while ((from = f.indexOf("SEARCH(", from)) >= 0) {
            searchCount++;
            from += 7;
        }
        assertEquals(1, searchCount, f);
        assertTrue(f.contains("RD总需求!$F$3:$F$400"), f);
        assertTrue(balanced(f), f);
    }

    @Test
    void modelDemandIsPlainSumifs() {
        BnExportContext ctx = BnExportContext.testInstance(new BnExportBounds(30, 20, 400, 1, 1, 1),
                java.util.List.of("W1"));
        String mine = BnFormulaBuilder.rdDemandWeekAtCol(ctx, 30, "$Q4", "$I4");
        assertTrue(mine.startsWith("IFERROR(SUMIFS("), mine);
        assertTrue(mine.contains("$I4"), mine);
        assertTrue(mine.contains("$Q4"), mine);
        assertFalse(mine.contains("INDEX"), mine);
        assertFalse(mine.contains("MATCH"), mine);
        assertFalse(mine.contains("LET"), mine);
        assertTrue(balanced(mine));
    }

    @Test
    void singleKeyLookupIsBoundedVlookup() {
        BnExportContext ctx = BnExportContext.testInstance(new BnExportBounds(30, 20, 1, 1, 1, 1),
                java.util.List.of("W1"));
        String buy = BnFormulaBuilder.matVlookup(ctx, BnSourceCols.MAT_BUY, "D8", "\"\"");
        assertTrue(buy.startsWith("IFERROR(VLOOKUP("));
        assertTrue(buy.contains("物料主数据!$C$2:$F$20"));
        assertFalse(buy.contains("INDEX"));
        assertFalse(buy.contains("MATCH"));
        String lt = BnFormulaBuilder.matLtVlookup(ctx, "D8");
        assertTrue(lt.startsWith("N("));
        assertFalse(lt.contains("LET"));
        assertFalse(lt.contains("INDEX"));
        assertTrue(balanced(buy));
        assertTrue(balanced(lt));
    }

    private static boolean balanced(String formula) {
        int n = 0;
        for (int i = 0; i < formula.length(); i++) {
            char c = formula.charAt(i);
            if (c == '(') {
                n++;
            } else if (c == ')') {
                n--;
            }
            if (n < 0) {
                return false;
            }
        }
        return n == 0;
    }

}
