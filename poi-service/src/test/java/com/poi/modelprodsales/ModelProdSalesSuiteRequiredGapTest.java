package com.poi.modelprodsales;

import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ModelProdSalesSuiteRequiredGapTest {

    @Test
    void emptyRequiredColumnBlocksSave() {
        Map<String, String> row = new LinkedHashMap<String, String>();
        row.put("项目号", "P1");
        row.put("总生产周期", "");
        String gap = ModelProdSalesUserSuiteService.requiredGapOfMaps(
                new String[]{"项目号", "总生产周期"},
                Collections.singletonList(row));
        assertEquals("第1套还没填：总生产周期", gap);
    }

    @Test
    void optionalColumnMayBeEmpty() {
        Map<String, String> row = new LinkedHashMap<String, String>();
        row.put("项目号", "P1");
        row.put("总生产周期", "");
        assertNull(ModelProdSalesUserSuiteService.requiredGapOfMaps(
                new String[]{"项目号"},
                Collections.singletonList(row)));
    }

    @Test
    void filledRequiredColumnPasses() {
        Map<String, String> row = new LinkedHashMap<String, String>();
        row.put("项目号", "P1");
        row.put("总生产周期", "12");
        assertNull(ModelProdSalesUserSuiteService.requiredGapOfMaps(
                new String[]{"项目号", "总生产周期"},
                Collections.singletonList(row)));
    }
}
