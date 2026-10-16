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
