package com.pva.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArrivalPlanSheetViewSanitizeTest {

    @Test
    void restoresShowGridLinesOffWhenMissing() {
        String raw = "<?xml version=\"1.0\"?><worksheet>"
                + "<sheetViews><sheetView workbookViewId=\"0\" zoomScale=\"60\">"
                + "<selection activeCell=\"A1\" sqref=\"A1\"/></sheetView></sheetViews>"
                + "<sheetData/></worksheet>";
        String fixed = ArrivalPlanFastViewService.polishWorksheetXml(raw);
        assertTrue(fixed.contains("showGridLines=\"0\""));
        assertTrue(fixed.indexOf("showGridLines") < fixed.indexOf("</sheetView>"));
    }

    @Test
    void stripsInvalidPaneSelections() {
        String raw = "<?xml version=\"1.0\"?><worksheet>"
                + "<sheetViews><sheetView zoomScale=\"60\" workbookViewId=\"0\">"
                + "<pane ySplit=\"8\" topLeftCell=\"A1\"/>"
                + "<selection activeCell=\"L735\" sqref=\"L735\"/>"
                + "</sheetView></sheetViews><sheetData/></worksheet>";
        String fixed = ArrivalPlanFastViewService.sanitizeSheetViews(raw);
        assertFalse(fixed.contains("L735"));
        assertTrue(fixed.contains("showGridLines=\"0\""));
        assertTrue(fixed.contains("topLeftCell=\"A1\""));
        assertTrue(fixed.contains("activeCell=\"A1\""));
    }
}