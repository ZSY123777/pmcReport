package com.poi.modelprodsales;

import org.junit.jupiter.api.Test;

import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ModelProdSalesProdSalesDataSupportTest {

    @Test
    void yearsCoveringRollingWindowFromJuly2026() {
        List<Integer> years = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(
                YearMonth.of(2026, 7));
        assertEquals(List.of(2026, 2027), years);
    }

    @Test
    void yearsCoveringRollingWindowFromJanuaryKeepsPriorPair() {
        // 1 月沿用上年窗口，避免 12→1 后变成当年+再下一年
        assertEquals(List.of(2025, 2026),
                ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(YearMonth.of(2026, 1)));
        assertEquals(List.of(2026, 2027),
                ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(YearMonth.of(2027, 1)));
    }

    @Test
    void yearsCoveringRollingWindowFromNovember() {
        List<Integer> years = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(
                YearMonth.of(2026, 11));
        assertEquals(List.of(2026, 2027), years);
    }

    @Test
    void yearsCoveringRollingWindowDecemberMatchesJanuaryNext() {
        assertEquals(
                ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(YearMonth.of(2026, 12)),
                ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(YearMonth.of(2027, 1)));
    }
}
