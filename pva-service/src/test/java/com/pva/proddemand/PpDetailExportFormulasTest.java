package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpDetailExportFormulasTest {

    @Test
    void planOutputWithoutNote_skipsDbQty() {
        Map<String, Object> po = Map.of(
                "Item", "Plan Output",
                "ProcessStage", "Module",
                "ProjectName", "P1",
                "ProjectCode", "C1",
                "LineType", "MFG");
        assertFalse(PpDetailExportFormulas.writeDbWeekQty(po, List.of(po), ""));
    }

    @Test
    void planInputOptical_writesDbQty() {
        Map<String, Object> pi = Map.of(
                "Item", "Plan Input",
                "ProcessStage", "Optical",
                "ProjectName", "P1",
                "ProjectCode", "C1",
                "LineType", "MFG",
                "BatchQty", "1000");
        assertTrue(PpDetailExportFormulas.writeDbWeekQty(pi, List.of(pi), ""));
    }

    @Test
    void planOutputWithStoredQty_writesDbQty() {
        Map<String, Object> po = Map.of(
                "Item", "Plan Output",
                "ProcessStage", "Module",
                "ProjectName", "P1",
                "ProjectCode", "C1",
                "LineType", "MFG");
        assertFalse(PpDetailExportFormulas.writeDbWeekQty(po, List.of(po), "", true));
    }

    @Test
    void storedActualQty_overlaysFormulaResult() {
        Map<String, Object> po = Map.of(
                "Item", "Plan Output",
                "ProcessStage", "光学",
                "ProjectName", "Sian G-1",
                "ProjectCode", "500613-2",
                "LineType", "Lab");
        assertFalse(PpDetailExportFormulas.shouldOverlayDbWeekQty(po, ""));
    }

    @Test
    void planOutputWithNote_writesDbQty() {
        Map<String, Object> po = Map.of(
                "Item", "Plan Output",
                "ProcessStage", "Module",
                "ProjectName", "P1",
                "ProjectCode", "C1",
                "LineType", "MFG");
        assertTrue(PpDetailExportFormulas.writeDbWeekQty(po, List.of(po), "override"));
    }
}
