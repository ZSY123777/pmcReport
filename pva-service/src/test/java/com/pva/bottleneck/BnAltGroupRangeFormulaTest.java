package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 验证大替代组「其他机种」行只生成 1 段 SUMIFS（料号用区域 $H5:$H9），
 * 而不是每颗料各拼一段完整 LET 再相加。
 */
class BnAltGroupRangeFormulaTest {

    private static BnExportContext ctx() {
        return BnExportContext.testInstance(new BnExportBounds(30, 20, 400, 1, 1, 40),
                List.of("9/22`9/30"), BnRdDemandSheetLayout.demandSummarySample());
    }

    private static int count(String f, String token) {
        return f.split(java.util.regex.Pattern.quote(token), -1).length - 1;
    }

    @Test
    void altGroupUsesPnRangeNotRepeatedBlocks() {
        BnExportContext c = ctx();
        List<String> members = List.of("204-0244-A1", "204-0244-A2", "204-0244-A3",
                "204-0244-A4", "204-0244-A5");
        String f = BnFormulaBuilder.modelOtherDemandWeekForMaterial(c, null, BnOutLayout.COL_WEEK_START,
                BnOutLayout.ROW_HDR, 5, List.of("$U$6"), true, members, "9/22`9/30", 10);

        System.out.println("[ALT] length=" + f.length());
        // 只应有 1 个 LET（原来 5 颗料 = 5 个 LET 相加）
        assertTrue(count(f, "LET(") == 1, "应只生成 1 段 LET，实际 " + count(f, "LET(") + ": " + f);
        // 料号用区域：$H5:$H9
        assertTrue(f.contains("$" + BnExcelRef.colLetter(BnOutLayout.COL_PN) + "5:$"
                + BnExcelRef.colLetter(BnOutLayout.COL_PN) + "9"), "料号应为整组区域: " + f);
        // 单段 SUMIFS；区域条件用 SUMPRODUCT 包住（SUM 会被 Excel 加隐式交叉 @，抓不全料号）
        assertTrue(f.contains("SUMPRODUCT(SUMIFS("), f);
        assertTrue(f.length() < 8192, "公式不能超长: " + f.length());
    }

    /** 3 颗料与 5 颗料的公式长度应几乎相同（不再随料数线性增长）。 */
    @Test
    void lengthDoesNotGrowWithMemberCount() {
        BnExportContext c = ctx();
        String f3 = BnFormulaBuilder.modelOtherDemandWeekForMaterial(c, null, BnOutLayout.COL_WEEK_START,
                BnOutLayout.ROW_HDR, 5, List.of("$U$6"), true,
                List.of("A1", "A2", "A3"), "9/22`9/30", 10);
        String f5 = BnFormulaBuilder.modelOtherDemandWeekForMaterial(c, null, BnOutLayout.COL_WEEK_START,
                BnOutLayout.ROW_HDR, 5, List.of("$U$6"), true,
                List.of("A1", "A2", "A3", "A4", "A5"), "9/22`9/30", 10);
        System.out.println("[ALT] 3members=" + f3.length() + " 5members=" + f5.length());
        // 只有区域终点的行号不同（5 vs 9），长度应相等
        assertTrue(Math.abs(f3.length() - f5.length()) <= 2,
                "长度不应随料数增长: 3颗=" + f3.length() + " 5颗=" + f5.length());
    }
}
