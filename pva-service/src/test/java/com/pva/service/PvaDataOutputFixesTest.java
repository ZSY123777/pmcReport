package com.pva.service;

import com.pva.excel.PvaStockKind;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 「二、数据输出」相关规则的单测（不连库）。 */
class PvaDataOutputFixesTest {

    @Test
    void stockKind203280564FromDescription() {
        Map<String, Object> row = new HashMap<String, Object>();
        row.put("MaterialField", "203");
        row.put("MaterialCategoryDesc", "成品-模块");
        assertEquals(PvaStockKind.FINISHED, PvaStockKind.of(row));

        row.put("MaterialField", "564");
        row.put("MaterialNo", "564-ABC");
        row.put("MaterialCategoryDesc", "半成品");
        assertEquals(PvaStockKind.SEMI, PvaStockKind.of(row));
    }

    @Test
    void doWipSummaryRowDetection() {
        Map<String, Object> total = new HashMap<String, Object>();
        total.put("OrderNo", "");
        total.put("Description", "合计");
        assertTrue(PvaReportService.isDoWipSummaryRowForTest(total));

        Map<String, Object> ok = new HashMap<String, Object>();
        ok.put("OrderNo", "60001234");
        ok.put("Description", "DO工单");
        assertFalse(PvaReportService.isDoWipSummaryRowForTest(ok));
    }

    @Test
    void wipPlantNormalization() {
        assertEquals("1000", PvaReportService.normalizeWipPlantForTest("1000"));
        assertEquals("5000", PvaReportService.normalizeWipPlantForTest("5000.0"));
    }

    @Test
    void exportKeepZeroForActualOutputQty() {
        assertTrue(PvaReportService.exportKeepZeroForTest("实际输出数量", "ActualOutputQty"));
        assertFalse(PvaReportService.exportKeepZeroForTest("WIP数量", "WipQty"));
    }

    @Test
    void amountColumnRecognizesCostHeaders() {
        assertTrue(PvaReportService.isAmountOrQtyColumnForTest("总实际成本", "TotalActualCost"));
        assertTrue(PvaReportService.isAmountOrQtyColumnForTest("实际成本借方", "ActualCostDebit"));
        assertTrue(PvaReportService.isAmountOrQtyColumnForTest("净价", "净价"));
        assertTrue(PvaReportService.isAmountOrQtyColumnForTest("USD汇率", "USD汇率"));
    }

    @Test
    void coerceDoWipDecimalFromText() {
        Map<String, Object> row = new HashMap<String, Object>();
        row.put("TotalActualCost", "1,234.56");
        PvaReportService.coerceDoWipDecimalForTest(row, "TotalActualCost", "总实际成本");
        assertEquals(new BigDecimal("1234.56"), row.get("TotalActualCost"));
    }
}
