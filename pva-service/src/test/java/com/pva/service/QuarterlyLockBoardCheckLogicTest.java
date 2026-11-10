package com.pva.service;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 锁板校验：所选 YYYYMM 下各表行数均 &gt; 0 即可（不要求 MAX 一致）。 */
class QuarterlyLockBoardCheckLogicTest {

    @Test
    void selectedVersionCanLockWhenAllHaveRowsEvenIfMaxDiffers() {
        List<Map<String, Object>> tables = new ArrayList<>();
        tables.add(row("研发物料消耗", "202609", 100, "202609"));
        tables.add(row("OPO", "202610", 50, "202609"));
        assertTrue(canLockAtSelected("202609", tables));
    }

    @Test
    void selectedVersionRejectsWhenAnyTableMissingRows() {
        List<Map<String, Object>> tables = new ArrayList<>();
        tables.add(row("研发物料消耗", "202609", 100, "202609"));
        tables.add(row("OPO", "202610", 0, "202609"));
        assertFalse(canLockAtSelected("202609", tables));
    }

    @Test
    void autoModeRejectsWhenMaxVersionsDiffer() {
        List<Map<String, Object>> tables = new ArrayList<>();
        tables.add(row("库存", "202609", 100, "202609"));
        tables.add(row("OPO", "202610", 50, "202610"));
        assertFalse(autoCanLock(tables));
    }

    private static Map<String, Object> row(String label, String maxVersion, long rowsAtMonth, String selected) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("label", label);
        m.put("maxVersion", maxVersion);
        m.put("rowsAtMonth", rowsAtMonth);
        m.put("ok", rowsAtMonth > 0);
        m.put("selected", selected);
        return m;
    }

    private static boolean canLockAtSelected(String monthYyyyMm, List<Map<String, Object>> tables) {
        return tables.stream().allMatch(r -> {
            long rows = ((Number) r.get("rowsAtMonth")).longValue();
            return rows > 0;
        }) && monthYyyyMm != null && monthYyyyMm.length() == 6;
    }

    private static boolean autoCanLock(List<Map<String, Object>> tables) {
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
        final String month = unifiedMax;
        return tables.stream().allMatch(r -> {
            String max = String.valueOf(r.get("maxVersion")).trim();
            long rows = ((Number) r.get("rowsAtMonth")).longValue();
            return max.equals(month) && rows > 0;
        });
    }
}
