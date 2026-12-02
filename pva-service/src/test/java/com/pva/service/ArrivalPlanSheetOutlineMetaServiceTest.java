package com.pva.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArrivalPlanSheetOutlineMetaServiceTest {

    @Test
    void parsesColAndRowOutlineLevels() {
        String xml = "<?xml version=\"1.0\"?>"
                + "<worksheet>"
                + "<sheetPr><outlinePr summaryRight=\"0\"/></sheetPr>"
                + "<cols><col min=\"5\" max=\"8\" outlineLevel=\"1\" hidden=\"1\"/>"
                + "<col min=\"10\" max=\"12\" outlineLevel=\"2\"/></cols>"
                + "<sheetData>"
                + "<row r=\"10\" outlineLevel=\"1\" hidden=\"1\"/>"
                + "<row r=\"11\" outlineLevel=\"2\"/>"
                + "</sheetData></worksheet>";
        ArrivalPlanSheetOutlineMetaService.SheetOutline so =
                ArrivalPlanSheetOutlineMetaService.parseSheetXml(xml);
        assertEquals(2, so.maxColLevel);
        assertEquals(2, so.maxRowLevel);
        assertTrue(!so.summaryRight);
        assertEquals(1, so.colLevel.get(4));
        assertEquals(2, so.colLevel.get(9));
        assertEquals(1, so.rowLevel.get(9));
        assertEquals(2, so.rowLevel.get(10));
    }
}