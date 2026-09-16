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
    void yearsCoveringRollingWindowFromJanuary() {
        List<Integer> years = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(
                YearMonth.of(2026, 1));
        assertEquals(List.of(2026, 2027), years);
    }

    @Test
    void yearsCoveringRollingWindowFromNovember() {
        List<Integer> years = ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(
                YearMonth.of(2026, 11));
        assertEquals(List.of(2026, 2027), years);
    }
}
