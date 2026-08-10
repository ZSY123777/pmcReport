package com.poi.modelprodsales.integrate;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ModelProdSalesLayoutTest {

    @Test
    void totalColCount_twoYears() {
        List<Integer> years = Arrays.asList(2026, 2027);
        assertEquals(14 + 24 + 6 + 96, ModelProdSalesLayout.totalColCount(years));
    }

    @Test
    void monthHeaderText_janFormat() {
        assertEquals("Jan-26", ModelProdSalesLayout.monthHeaderText(2026, 1));
        assertEquals("Dec-27", ModelProdSalesLayout.monthHeaderText(2027, 12));
    }

    @Test
    void weekHeaderText_format() {
        assertEquals("26/1/1", ModelProdSalesLayout.weekHeaderText(2026, 1, 0));
        assertEquals("26/1/22", ModelProdSalesLayout.weekHeaderText(2026, 1, 3));
    }

    @Test
    void columnMap_sections() {
        List<Integer> years = Arrays.asList(2026, 2027);
        ModelProdSalesColumnMap map = ModelProdSalesLayout.columnMap(years);
        assertEquals(14, map.monthStart());
        assertEquals(37, map.monthEnd());
        assertEquals(38, map.spacerLeft());
        assertEquals(39, map.bridgeStart());
        assertEquals(42, map.bridgeEnd());
        assertEquals(43, map.spacerRight());
        assertEquals(44, map.weekStart());
        assertEquals(139, map.weekEnd());
        assertEquals(140, map.totalCols());
    }

    @Test
    void weekColAfterBridgeSpacers() {
        List<Integer> years = Arrays.asList(2026);
        ModelProdSalesColumnMap map = ModelProdSalesLayout.columnMap(years);
        assertEquals(map.weekCol(0, 1, 0), map.spacerRight() + 1);
    }
}
