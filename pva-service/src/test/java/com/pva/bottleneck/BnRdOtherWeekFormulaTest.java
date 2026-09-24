package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class BnRdOtherWeekFormulaTest {

    @Test
    void rdOtherWeekMatchesRdHeaderToOutputColumn() {
        BnExportContext ctx = BnExportContext.testInstance(
                new BnExportBounds(100, 80, 200, 150, 60, 40),
                java.util.List.of("12/1~12/7", "12/8~12/14"));
        int outCol = BnOutLayout.COL_WEEK_START;
        String f = BnFormulaBuilder.rdOtherWeek(ctx, outCol, "\"110-0001\"", "$Q$5");
        assertTrue(f.contains("RD总需求"), f);
        assertTrue(f.contains("MATCH"), f);
        assertTrue(f.contains("SUMIFS"), f);
        assertTrue(f.contains("<>\"&$Q$5"), f);
        assertTrue(f.contains(BnExcelRef.addrAbsCol(outCol, BnOutLayout.ROW_HDR)), f);
    }
}
