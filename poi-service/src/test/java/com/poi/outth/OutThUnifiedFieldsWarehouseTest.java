package com.poi.outth;

import com.poi.entity.OutThDetail;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OutThUnifiedFieldsWarehouseTest {

    private static Map<String, Object> minimalValidRow() {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("warehouseLocation", "9030");
        row.put("factoryCode", "1000");
        row.put("actualSuzhouDate", "2026/08/14");
        row.put("project", "P1");
        row.put("projectNo", "PN1");
        row.put("poSample", "PO");
        row.put("model", "260-TEST");
        return row;
    }

    @Test
    void validateRequired_rejectsMissingWarehouse() {
        Map<String, Object> row = minimalValidRow();
        row.remove("warehouseLocation");
        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> OutThUnifiedFields.validateRequired(row));
        assertTrue(ex.getMessage().contains("仓位"));
    }

    @Test
    void validateRequired_acceptsWithWarehouse() {
        assertDoesNotThrow(() -> OutThUnifiedFields.validateRequired(minimalValidRow()));
    }

    @Test
    void applyToDetail_persistsFactoryAndSap() {
        OutThDetail detail = new OutThDetail();
        OutThUnifiedFields.applyToDetail(detail, minimalValidRow());
        assertEquals("1000", detail.getFactoryArea());
        assertEquals("9030", detail.getWarehouseType());
    }

    @Test
    void toRowMap_exposesWarehouseFields() {
        OutThDetail detail = new OutThDetail();
        detail.setId(1L);
        detail.setFactoryArea("1000");
        detail.setWarehouseType("9030");
        detail.setProject("P1");
        detail.setProjectNo("PN1");
        detail.setPoSample("PO");
        detail.setModel("260-TEST");
        detail.setActualSuzhouDate("2026/08/14");
        Map<String, Object> row = OutThUnifiedFields.toRowMap(detail, "待办");
        assertEquals("1000", row.get("factoryCode"));
        assertEquals("9030", row.get("warehouseLocation"));
    }
}
