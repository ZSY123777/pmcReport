package com.poi.bottleneck.integrate;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BottleneckSelectedModelsParamTest {

    @Test
    void resolve_prefersJson_preservesCommasInModelName() {
        String json = "[\"6.4T NPO 4DR8 ILS Gen1, Sipho, 655\",\"PCIe7 NPO ILS Gen1, Sipho, 688\"]";
        // 模拟 Spring 把带逗号的机种拆成 3 段
        List<String> broken = List.of("6.4T NPO 4DR8 ILS Gen1", "Sipho", "655");
        List<String> got = BottleneckSelectedModelsParam.resolve(json, broken);
        assertEquals(List.of(
                "6.4T NPO 4DR8 ILS Gen1, Sipho, 655",
                "PCIe7 NPO ILS Gen1, Sipho, 688"), got);
    }

    @Test
    void resolve_emptyJson_fallsBackToSingleModel() {
        List<String> got = BottleneckSelectedModelsParam.resolve(null,
                List.of("6.4T NPO 4DR8 ILS Gen1, Sipho, 655"));
        assertEquals(List.of("6.4T NPO 4DR8 ILS Gen1, Sipho, 655"), got);
    }
}
