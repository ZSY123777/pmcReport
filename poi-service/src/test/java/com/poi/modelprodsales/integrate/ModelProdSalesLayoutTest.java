package com.poi.modelprodsales.integrate;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ModelProdSalesLayoutTest {

    @Test
    void totalColCount_twoYears() {
        List<Integer> years = Arrays.asList(2026, 2027);
        // 固定20 + 月24 + Total/备注2 + 周96
        assertEquals(20 + 24 + 2 + 96, ModelProdSalesLayout.totalColCount(years));
    }

    @Test
    void monthHeaderText_yyyyMmFormat() {
        assertEquals("2026-01", ModelProdSalesLayout.monthHeaderText(2026, 1));
        assertEquals("2027-12", ModelProdSalesLayout.monthHeaderText(2027, 12));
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
        assertEquals(20, map.monthStart());
        assertEquals(43, map.monthEnd());
        assertEquals(-1, map.spacerLeft());
        assertEquals(44, map.bridgeStart());
        assertEquals(45, map.bridgeEnd());
        assertEquals(-1, map.spacerRight());
        assertEquals(46, map.weekStart());
        assertEquals(141, map.weekEnd());
        assertEquals(142, map.totalCols());
    }

    @Test
    void weekColAfterBridge() {
        List<Integer> years = Arrays.asList(2026);
        ModelProdSalesColumnMap map = ModelProdSalesLayout.columnMap(years);
        assertEquals(map.weekCol(0, 1, 0), map.bridgeEnd() + 1);
    }

    @Test
    void categoryAtColumnT() {
        assertEquals(19, ModelProdSalesLayout.COL_ITEM);
        assertEquals("类别", ModelProdSalesLayout.FIXED_HEADERS[19]);
        assertEquals("部门", ModelProdSalesLayout.FIXED_HEADERS[0]);
        assertEquals("总生产周期", ModelProdSalesLayout.FIXED_HEADERS[17]);
        assertEquals("PIC版本", ModelProdSalesLayout.FIXED_HEADERS[18]);
        assertEquals("SM/MM", ModelProdSalesLayout.FIXED_HEADERS[5]);
        assertEquals("平台", ModelProdSalesLayout.FIXED_HEADERS[6]);
        assertEquals("大机种", ModelProdSalesLayout.FIXED_HEADERS[7]);
        assertEquals("机种-DP/MRP", ModelProdSalesLayout.FIXED_HEADERS[8]);
    }
}
