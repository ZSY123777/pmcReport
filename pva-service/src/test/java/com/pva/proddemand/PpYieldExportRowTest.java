package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

class PpYieldExportRowTest {

    @Test
    void mfgAndLabKeepSeparateYieldValues() {
        Map<Integer, Map<String, Object>> meta = new LinkedHashMap<>();
        meta.put(1, row(1, "MFG", "0.80"));
        meta.put(2, row(2, "LAB", "0.90"));
        // 不同线别：key 不同，firstYieldValue 各取各行
        Map<Integer, Map<Integer, BigDecimal>> byCol = new HashMap<>();
        byCol.put(1, Map.of(20, new BigDecimal("0.80")));
        byCol.put(2, Map.of(20, new BigDecimal("0.90")));
        String mfgKey = PpProjectLineCanon.projectProcessKey(meta.get(1));
        String labKey = PpProjectLineCanon.projectProcessKey(meta.get(2));
        assertEquals(new BigDecimal("0.80"),
                PpProjectLineCanon.firstYieldValue(mfgKey, 20, meta, byCol));
        assertEquals(new BigDecimal("0.90"),
                PpProjectLineCanon.firstYieldValue(labKey, 20, meta, byCol));
        assertNotEquals(mfgKey, labKey);
    }

    private static Map<String, Object> row(int rowNo, String line, String sub) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("RowNo", rowNo);
        m.put("ProjectName", "P1");
        m.put("ProjectCode", "C1");
        m.put("ProcessStage", "光学");
        m.put("LineType", line);
        m.put("ProcessSub", sub);
        return m;
    }
}
