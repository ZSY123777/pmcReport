package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PpProcessCycleTest {

    @Test
    void keepsGroupCycleSign() {
        assertEquals(-4, PpProcessCycle.excelColumnOffset("-4"));
        assertEquals(4, PpProcessCycle.excelColumnOffset("4"));
        assertEquals(4, PpProcessCycle.excelColumnOffsetFromWeekIndex(4));
        assertEquals(-4, PpProcessCycle.excelColumnOffsetFromWeekIndex(-4));
    }

    @Test
    void poResolvesCycleFromTrioWithoutFlipping() {
        Map<String, Object> po = new HashMap<>();
        po.put("PC", "PC1");
        po.put("ProductFamily", "F");
        po.put("PM", "PM");
        po.put("ProjectName", "P1");
        po.put("ProjectCode", "C1");
        po.put("BatchQty", "1000");
        po.put("LineType", "MFG");
        po.put("ProcessStage", "光学");
        po.put("Item", "Plan Output");
        po.put("ProcessSub", "");
        Map<String, Object> pi = Map.of(
                "PC", "PC1",
                "ProductFamily", "F",
                "PM", "PM",
                "ProjectName", "P1",
                "ProjectCode", "C1",
                "BatchQty", "1000",
                "LineType", "MFG",
                "ProcessStage", "光学",
                "Item", "Plan Input",
                "ProcessSub", "-4");
        assertEquals(-4, PpProcessCycle.resolveWeekIndexOffset(po, List.of(po, pi)));
        assertEquals("-4", PpProcessCycle.excelCellTextForPo(po, List.of(po, pi)));
        PpProcessCycle.normalizeProcessSubForExcel(po, List.of(po, pi));
        assertEquals("-4", po.get("ProcessSub"));
    }

    @Test
    void existingCycleIsNotRewritten() {
        Map<String, Object> po = new HashMap<>();
        po.put("Item", "Plan Output");
        po.put("ProcessSub", "4");
        PpProcessCycle.normalizeProcessSubForExcel(po, List.of(po));
        assertEquals("4", po.get("ProcessSub"));
    }
}
