package com.pva;

import com.pva.service.PvaInventoryEditService;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PvaMcScopeTest {

    @Test
    void stockRole_rawOnlyMc_finishedOnlyPc() {
        assertTrue(PvaMcScope.allowsStockRole("mcUser", "mcUser", "pcUser", "原材料"));
        assertFalse(PvaMcScope.allowsStockRole("pcUser", "mcUser", "pcUser", "原材料"));
        assertTrue(PvaMcScope.allowsStockRole("pcUser", "mcUser", "pcUser", "成品"));
        assertTrue(PvaMcScope.allowsStockRole("pcUser", "mcUser", "pcUser", "半成品"));
        assertFalse(PvaMcScope.allowsStockRole("mcUser", "mcUser", "pcUser", "成品"));
        assertTrue(PvaMcScope.allowsStockRole("both", "both", "both", "原材料"));
        assertTrue(PvaMcScope.allowsStockRole("both", "both", "both", "成品"));
    }

    @Test
    void rowAllowed_matchesPcOnRow() {
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("Mc", "otherMc");
        row.put("Pc", "pcUser");
        assertTrue(PvaMcScope.rowAllowed(row, "pcUser", null));
    }

    @Test
    void foreignSubmitRow_pcSubmitterNotForeign() {
        Map<String, Object> row = new HashMap<String, Object>();
        row.put("Mc", "otherMc");
        row.put("Pc", "pcUser");
        row.put("LastSubmitUser", "pcUser");
        assertFalse(PvaInventoryEditService.isForeignSubmitRow(row));
    }

    @Test
    void foreignSubmitRow_otherSubmitterIsForeign() {
        Map<String, Object> row = new HashMap<String, Object>();
        row.put("Mc", "mcA");
        row.put("Pc", "pcB");
        row.put("LastSubmitUser", "someoneElse");
        assertTrue(PvaInventoryEditService.isForeignSubmitRow(row));
    }
}
