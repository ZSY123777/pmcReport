package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PpDetailMetaCarryTest {

    @Test
    void fillListCarriesProjectNameToPlanOutputRow() {
        List<Map<String, Object>> rows = new ArrayList<>();
        rows.add(row("Plan Input", "500694-1", "1.6T OSFP", "PC-A"));
        rows.add(row("Real Input", "", "", ""));
        rows.add(row("Plan Output", "", "", ""));
        PpDetailMetaCarry.fillList(rows);
        assertEquals("500694-1", rows.get(2).get("ProjectCode"));
        assertEquals("1.6T OSFP", rows.get(2).get("ProjectName"));
        assertEquals("PC-A", rows.get(2).get("PC"));
    }

    @Test
    void importFillFieldUpdatesCarry() {
        Map<String, Object> carry = PpDetailMetaCarry.newCarryState();
        assertEquals("A", PpDetailMetaCarry.fillField(carry, "ProjectName", "A"));
        assertEquals("A", PpDetailMetaCarry.fillField(carry, "ProjectName", ""));
    }

    private static Map<String, Object> row(String item, String code, String name, String pc) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("Item", item);
        m.put("ProjectCode", code);
        m.put("ProjectName", name);
        m.put("PC", pc);
        return m;
    }
}
