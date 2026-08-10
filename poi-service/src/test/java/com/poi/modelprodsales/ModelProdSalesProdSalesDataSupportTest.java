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
        // 历史 Jan–Jun 2026 + 向前 24 月至 2028-06
        assertEquals(List.of(2026, 2027, 2028), years);
    }

    @Test
    void yearsCoveringRollingWindowFromJanuary() {
        List<Integer> years = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(
                YearMonth.of(2026, 1));
        // 历史补上年 10–12 + 向前 24 月至 2027-12
        assertEquals(List.of(2025, 2026, 2027), years);
    }

    @Test
    void yearsCoveringRollingWindowFromNovember() {
        List<Integer> years = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(
                YearMonth.of(2026, 11));
        // 历史 Jan–Oct 2026 + 向前至 2028-10
        assertEquals(List.of(2026, 2027, 2028), years);
    }
}
