package com.poi.bottleneck.integrate;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BottleneckIntegrateModelFilterTest {

    @Test
    void filter_exactIgnoreCaseAndNormalize() {
        List<String> all = List.of("12.8T XPO 8DR8", "PCIE Gn1, 688");
        assertEquals(List.of("12.8T XPO 8DR8"),
                BottleneckIntegrateModelRunner.filterSelectedModels(all, List.of("12.8t xpo 8dr8")));
        assertEquals(all, BottleneckIntegrateModelRunner.filterSelectedModels(all, List.of()));
        assertEquals(all, BottleneckIntegrateModelRunner.filterSelectedModels(all, null));
        assertTrue(BottleneckIntegrateModelRunner.filterSelectedModels(all, List.of("不存在")).isEmpty());
    }

    @Test
    void emptySelectionMsg_includesBothSides() {
        String msg = BottleneckIntegrateModelRunner.buildEmptySelectionMsg(
                List.of("A", "B"), List.of("乱码机种"));
        assertTrue(msg.contains("「乱码机种」"));
        assertTrue(msg.contains("「A」"));
        assertTrue(msg.contains("「B」"));
    }
}
