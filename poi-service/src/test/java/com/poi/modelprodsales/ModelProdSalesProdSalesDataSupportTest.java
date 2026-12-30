package com.poi.modelprodsales;

import org.junit.jupiter.api.Test;

import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ModelProdSalesProdSalesDataSupportTest {

    @Test
    void yearsCoveringRollingWindow_2026SeasonKeeps2026And2027() {
        assertEquals(List.of(2026, 2027),
                ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(YearMonth.of(2026, 7)));
        assertEquals(List.of(2026, 2027),
                ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(YearMonth.of(2026, 11)));
        assertEquals(List.of(2026, 2027),
                ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(YearMonth.of(2026, 12)));
        assertEquals(List.of(2025, 2026),
                ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(YearMonth.of(2026, 1)));
    }

    @Test
    void yearsCoveringRollingWindow_2027SeasonLockedTo2026And2027() {
        assertEquals(List.of(2026, 2027),
                ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(YearMonth.of(2027, 1)));
        assertEquals(List.of(2026, 2027),
                ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(YearMonth.of(2027, 2)));
        assertEquals(List.of(2026, 2027),
                ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(YearMonth.of(2027, 12)));
    }

    @Test
    void yearsCoveringRollingWindow_decemberMatchesJanuaryNext() {
        assertEquals(
                ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(YearMonth.of(2026, 12)),
                ModelProdSalesProdSalesDataSupport.yearsCoveringRollingWindow(YearMonth.of(2027, 1)));
    }

    @Test
    void plantYearsForPeriod_2026KeepsOldWindow_2027UsesConfigDefault() {
        assertEquals(List.of(2026, 2027),
                ModelProdSalesProdSalesDataSupport.plantYearsForPeriod(YearMonth.of(2026, 12)));
        assertEquals(List.of(2027),
                ModelProdSalesProdSalesDataSupport.plantYearsForPeriod(YearMonth.of(2027, 1)));
        assertEquals(List.of(2026, 2027, 2028),
                ModelProdSalesProdSalesDataSupport.projectYearsForPeriod(YearMonth.of(2026, 12)));
        assertEquals(List.of(2027, 2028),
                ModelProdSalesProdSalesDataSupport.projectYearsForPeriod(YearMonth.of(2027, 1)));
    }
}
