package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNotEquals;

class PpDetailMergesTest {

    @Test
    void trioKeySeparatesFactoryAndProcess() {
        Map<String, Object> optical = meta("1000", "Lab", "光学");
        Map<String, Object> module5000 = meta("5000", "Lab", "Module");
        assertNotEquals(PpDetailMerges.trioKey(optical), PpDetailMerges.trioKey(module5000));
    }

    @Test
    void mergeGroupsDoNotSpanDifferentBatchQty() {
        List<Map<String, Object>> metas = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            metas.add(meta("1000", "Lab", "光学"));
        }
        for (int i = 0; i < 3; i++) {
            metas.add(meta("5000", "Lab", "Module"));
        }
        List<int[]> merges = new ArrayList<>();
        java.util.Map<String, Integer> cols = new java.util.LinkedHashMap<>();
        cols.put("PC", 0);
        cols.put("产品组", 1);
        cols.put("PM", 2);
        cols.put("项目名称", 3);
        cols.put("项目代码", 4);
        cols.put("厂区", 5);
        cols.put("线别", 6);
        cols.put("制程", 7);
        cols.put("制程周期", 8);
        cols.put("优先级", 9);
        cols.put("Item", 10);
        PpSheetLayout layout = PpSheetLayout.forNameMap(cols, true);
        PpDetailMerges.merge(layout, metas, 10,
                (col0, r0, r1) -> merges.add(new int[] { r0, r1 }));
        boolean spansSix = merges.stream().anyMatch(m -> m[1] - m[0] + 1 >= 6);
        org.junit.jupiter.api.Assertions.assertFalse(spansSix, "must not merge 1000 optical with 5000 module");
    }

    private static Map<String, Object> meta(String batch, String line, String process) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("PC", "pc");
        m.put("ProductFamily", "g");
        m.put("PM", "pm");
        m.put("ProjectName", "n");
        m.put("ProjectCode", "500612-1");
        m.put("BatchQty", batch);
        m.put("LineType", line);
        m.put("ProcessStage", process);
        m.put("Item", "Plan Input");
        return m;
    }
}
