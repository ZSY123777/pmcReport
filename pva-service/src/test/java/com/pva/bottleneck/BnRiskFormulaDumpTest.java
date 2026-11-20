package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.util.List;

/** 打印风险公式全文，便于人工核对逻辑。 */
class BnRiskFormulaDumpTest {

    @Test
    void dump() {
        BnExportContext ctx = BnExportContext.testInstance(new BnExportBounds(30, 20, 400, 1, 1, 40),
                List.of("9/22`9/30", "10/1`10/7"), BnRdDemandSheetLayout.demandSummarySample());
        String prod = BnModelRiskFormula.prodRiskFormula(5, 12, 40);
        System.out.println("[RISK] prod len=" + prod.length());
        System.out.println("[RISK] " + prod);
        String ord = BnModelRiskFormula.ordRiskFormula(5, 14, 40);
        System.out.println("[RISK] ord len=" + ord.length());
        // 天数行公式
        String days = BnFormulaBuilder.weekCumDaysUniversalRow(BnOutLayout.COL_WEEK_START,
                BnOutLayout.ROW_HDR, BnOutLayout.ROW_LT_DAYS);
        System.out.println("[DAYS] " + days);
    }
}
