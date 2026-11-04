package com.pva.service;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 锁板校验：各表 max VersionNo 须一致且等于所选月份（逻辑与 buildLockBoardCheck 一致）。 */
class QuarterlyLockBoardCheckLogicTest {

    @Test
    void rejectsWhenMaxVersionsDiffer() {
        List<Map<String, Object>> tables = new ArrayList<>();
        tables.add(row("库存", "202609", 100));
        tables.add(row("OPO", "202610", 50));
        assertFalse(canLock("202610", tables));
    }

    @Test
    void acceptsWhenAllMatchSelectedMonth() {
        List<Map<String, Object>> tables = new ArrayList<>();
        tables.add(row("库存", "202610", 100));
        tables.add(row("OPO", "202610", 50));
        assertTrue(canLock("202610", tables));
    }

    @Test
    void rejectsWhenUnifiedMaxDiffersFromSelection() {
        List<Map<String, Object>> tables = new ArrayList<>();
        tables.add(row("库存", "202610", 100));
        tables.add(row("OPO", "202610", 50));
        assertFalse(canLock("202609", tables));
    }

    private static Map<String, Object> row(String label, String maxVersion, long rowsAtMonth) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("label", label);
        m.put("maxVersion", maxVersion);
        m.put("rowsAtMonth", rowsAtMonth);
        m.put("ok", maxVersion.equals("202610") && rowsAtMonth > 0);
        return m;
    }

    private static boolean canLock(String monthYyyyMm, List<Map<String, Object>> tables) {
        String unifiedMax = null;
        boolean versionsAgree = true;
        for (Map<String, Object> t : tables) {
            String max = String.valueOf(t.get("maxVersion")).trim();
            if (max.isEmpty()) {
                versionsAgree = false;
                continue;
            }
            if (unifiedMax == null) {
                unifiedMax = max;
            } else if (!unifiedMax.equals(max)) {
                versionsAgree = false;
            }
        }
        if (!versionsAgree || unifiedMax == null) {
            return false;
        }
        if (!unifiedMax.equals(monthYyyyMm)) {
            return false;
        }
        return tables.stream().allMatch(r -> {
            String max = String.valueOf(r.get("maxVersion")).trim();
            long rows = ((Number) r.get("rowsAtMonth")).longValue();
            return max.equals(monthYyyyMm) && rows > 0;
        });
    }
}
