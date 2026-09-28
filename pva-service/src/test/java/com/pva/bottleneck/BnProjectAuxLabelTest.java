package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnProjectAuxLabelTest {

    @Test
    void normalizeFormulaToSuffixOnly() {
        assertEquals(BnDemandSummaryValues.GROUP_OPTICAL_DP,
                BottleneckStyledExporter.normalizeProjectAuxLabel("=E5&\"光学投产-DP\""));
        assertEquals(BnDemandSummaryValues.GROUP_BN_ALLOC,
                BottleneckStyledExporter.normalizeProjectAuxLabel("E12&\"瓶颈分配-物料\""));
    }

    @Test
    void normalizeEvaluatedDisplayStripsModelPrefix() {
        String display = "PCIe7 NPO ILS Gen1.1, Siph, 68CH 瓶颈分配-物料";
        assertEquals(BnDemandSummaryValues.GROUP_BN_ALLOC,
                BottleneckStyledExporter.normalizeProjectAuxLabel(display));
    }

    @Test
    void exportFormulaReferencesSameRowModelColumn() {
        assertEquals("E8&\"光学投产-DP\"",
                BottleneckStyledExporter.projectAuxConcatFormula(8, BnDemandSummaryValues.GROUP_OPTICAL_DP));
    }

    @Test
    void defaultSuffixByRowInModelGroup() {
        assertEquals(BnDemandSummaryValues.GROUP_OPTICAL_DP,
                BottleneckStyledExporter.defaultProjectAuxSuffix(0));
        assertEquals(BnDemandSummaryValues.GROUP_BN_ALLOC,
                BottleneckStyledExporter.defaultProjectAuxSuffix(1));
        assertTrue(BottleneckStyledExporter.defaultProjectAuxSuffix(2).isEmpty());
    }
}
