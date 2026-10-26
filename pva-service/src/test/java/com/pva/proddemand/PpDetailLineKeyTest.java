package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PpDetailLineKeyTest {

    @Test
    void sameProjectDifferentProcessSub_collapsesToOneKey() {
        Map<String, Object> a = Map.of(
                "PC", "付海飞",
                "ProductFamily", "预研",
                "PM", "李野",
                "ProjectName", "1.6T OSFP224 2xFR4 6KM",
                "ProjectCode", "500699-1",
                "BatchQty", "1000 Lab",
                "LineType", "光学",
                "ProcessStage", "Module",
                "ProcessSub", "4",
                "Item", "Plan Input");
        Map<String, Object> b = Map.of(
                "PC", "付海飞",
                "ProductFamily", "预研",
                "PM", "李野",
                "ProjectName", "1.6T OSFP224 2xFR4 6KM",
                "ProjectCode", "500699-1",
                "BatchQty", "1000 Lab",
                "LineType", "光学",
                "ProcessStage", "Module",
                "ProcessSub", "1",
                "Item", "Plan Input");
        assertEquals(PpDetailLineKey.of(a), PpDetailLineKey.of(b));
    }
}
