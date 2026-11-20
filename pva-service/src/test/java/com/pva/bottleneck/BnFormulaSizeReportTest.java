package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** 打印关键公式长度，用于评估打开/重算开销（非断言性能，仅做规模参考）。 */
class BnFormulaSizeReportTest {

    private static BnExportContext ctx() {
        return BnExportContext.testInstance(new BnExportBounds(30, 20, 400, 1, 1, 40),
                List.of("9/22`9/30"), BnRdDemandSheetLayout.demandSummarySample());
    }

    @Test
    void reportSizes() {
        BnExportContext c = ctx();
        print("modelDemandWeek", BnFormulaBuilder.modelDemandWeek(c, null, BnOutLayout.COL_WEEK_START,
                BnOutLayout.ROW_HDR, "$Q4", "$I4", "9/22`9/30"));
        print("planWeekRefByKey", BnFormulaBuilder.planWeekRefByKey(c, "\"机种A\"", "$O5", 17, 1));
        print("summaryDemandWeekForPnRange", BnFormulaBuilder.summaryDemandWeekForPnRange(c, "$N8", "$D$8:$D$8",
                BnDemandSummaryValues.GROUP_BN_ALLOC, "T$8"));
        print("summaryRange(4pn)", BnFormulaBuilder.summaryDemandWeekForPnRange(c, "$N8", "$D$8:$D$11",
                BnDemandSummaryValues.GROUP_BN_ALLOC, "T$8"));
        print("rdDemandUsageForPnRange", BnFormulaBuilder.rdDemandUsageForPnRange(c, "$N8", "$D$8:$D$8"));
        print("bomQtySum(PCBA)", BnFormulaBuilder.bomQtySumForProcess(c, "$Q4", "PCBA", "$I4"));
        print("bomDescVlookup", BnFormulaBuilder.bomDescVlookup(c, "$H5"));
        assertTrue(true);
    }

    private static void print(String name, String f) {
        System.out.println("[SIZE] " + name + " = " + f.length());
    }
}
