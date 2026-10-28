package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PpProjectLineCanonExportMetaTest {

    @Test
    void exportMetaDoesNotOverwriteBatchQtyFromOtherFactory() {
        Map<String, Object> canonRow = row("1000", "Lab", "Module");
        Map<String, Map<String, Object>> canon = Map.of(
                PpProjectLineCanon.projectProcessKey(canonRow), canonRow);
        Map<String, Object> module5000 = row("5000", "Lab", "Module");
        module5000.put("BatchQty", "5000");
        Map<String, Object> out = PpProjectLineCanon.exportMeta(module5000, canon);
        assertEquals("5000", String.valueOf(out.get("BatchQty")).trim());
    }

    private static Map<String, Object> row(String batch, String line, String process) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("ProjectName", "n");
        m.put("ProjectCode", "500612-1");
        m.put("BatchQty", batch);
        m.put("LineType", line);
        m.put("ProcessStage", process);
        m.put("Item", "Plan Input");
        return m;
    }
}
