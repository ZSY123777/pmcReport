package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PpProjectLineCanonTest {

    @Test
    void canonSeparatesLineType() {
        Map<String, Object> mfg = Map.of(
                "RowNo", 2,
                "ProjectName", "P1",
                "ProjectCode", "C1",
                "ProcessStage", "光学",
                "LineType", "MFG",
                "ProcessSub", "-4",
                "JoinColB", "KEY-MFG");
        Map<String, Object> lab = Map.of(
                "RowNo", 5,
                "ProjectName", "P1",
                "ProjectCode", "C1",
                "ProcessStage", "光学",
                "LineType", "LAB",
                "ProcessSub", "0",
                "JoinColB", "KEY-LAB");
        Map<String, Map<String, Object>> canon = PpProjectLineCanon.index(List.of(lab, mfg));
        assertEquals(2, canon.size());
        Map<String, Object> labOut = PpProjectLineCanon.exportMeta(lab, canon);
        assertEquals("0", String.valueOf(labOut.get("ProcessSub")));
        assertEquals("KEY-LAB", String.valueOf(labOut.get("JoinColB")));
        assertEquals("LAB", String.valueOf(labOut.get("LineType")));

        Map<String, Object> labWithCycle = new LinkedHashMap<>(lab);
        labWithCycle.put("ProcessSub", "2");
        Map<String, Object> keep = PpProjectLineCanon.exportMeta(labWithCycle, canon);
        assertEquals("2", String.valueOf(keep.get("ProcessSub")));
    }

    @Test
    void dedupesWithinSameLineType() {
        List<Map<String, Object>> rows = List.of(
                Map.of("RowNo", 1, "ProjectName", "A", "ProjectCode", "1", "ProcessStage", "Module", "LineType", "LAB"),
                Map.of("RowNo", 2, "ProjectName", "A", "ProjectCode", "1", "ProcessStage", "Module", "LineType", "MFG"),
                Map.of("RowNo", 3, "ProjectName", "A", "ProjectCode", "1", "ProcessStage", "Module", "LineType", "MFG"));
        assertEquals(2, PpProjectLineCanon.dedupeYieldRows(rows).size());
    }
}
