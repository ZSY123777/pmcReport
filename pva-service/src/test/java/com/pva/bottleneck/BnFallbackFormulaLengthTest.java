package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 兜底公式（解析不到 RD 列号时）不能溢出：
 * 多机种排除时列号只算一次，公式长度必须远低于 Excel 8192 上限。
 */
class BnFallbackFormulaLengthTest {

    private static BnExportContext ctx() {
        return BnExportContext.testInstance(new BnExportBounds(30, 20, 400, 1, 1, 40),
                List.of("9/22`9/30"), BnRdDemandSheetLayout.demandSummarySample());
    }

    @Test
    void fallbackIsNotEmpty() {
        BnExportContext c = ctx();
        String f = BnFormulaBuilder.modelDemandWeek(c, null, BnOutLayout.COL_WEEK_START, BnOutLayout.ROW_HDR,
                "$Q4", "$I4", "9/22`9/30");
        assertFalse(f.isEmpty(), "解析不到列号应走兜底而不是留空");
        assertTrue(f.contains("SUMIFS"), f);
        assertTrue(f.length() < 8192, "兜底公式超长: " + f.length());
    }

    @Test
    void multiModelFallbackStaysShort() {
        BnExportContext c = ctx();
        List<String> models = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            models.add("$Q" + (4 + i));
        }
        String f = BnFormulaBuilder.modelOtherDemandExcluding(c, null, BnOutLayout.COL_WEEK_START,
                BnOutLayout.ROW_HDR, models, "$I4", "9/22`9/30");
        assertTrue(f.length() < 8192, "8 机种兜底公式超长(" + f.length() + "): " + f);
        // 列号表达式只应出现一次
        int letCount = f.split("LET\\(", -1).length - 1;
        assertTrue(letCount <= 1, "列号 LET 应只有 1 个，实际 " + letCount);
        int matchCount = f.split("MATCH\\(1,INDEX", -1).length - 1;
        assertTrue(matchCount <= 2, "表头 MATCH 不应重复拼 N 遍，实际 " + matchCount + " 次");
    }
}
