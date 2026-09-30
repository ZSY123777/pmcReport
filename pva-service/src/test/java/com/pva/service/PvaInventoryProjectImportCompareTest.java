package com.pva.service;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PvaInventoryProjectImportCompareTest {

    @Test
    void projectNameChanged_detectsTestVersusLongName() throws Exception {
        Map<String, String[]> lookup = new HashMap<>();
        lookup.put("TEST", new String[]{"TEST", "5012345"});
        lookup.put("5012345", new String[]{"TEST", "5012345"});
        lookup.put("12.8T XPO 8DR8 TRO,Sipho", new String[]{"12.8T XPO 8DR8 TRO,Sipho", "500631-2"});
        lookup.put("500631-2", new String[]{"12.8T XPO 8DR8 TRO,Sipho", "500631-2"});

        Map<String, String> db = new LinkedHashMap<>();
        db.put("ProjectName", "12.8T XPO 8DR8 TRO,Sipho");
        db.put("ProjectNo", "500631-2");

        Map<String, String> parsed = new LinkedHashMap<>();
        parsed.put("ProjectName", "TEST");

        assertTrue(invokeProjectChanged("TEST", db, lookup));
        assertTrue(invokeHasChanges(parsed, db, lookup));
    }

    private static boolean invokeProjectChanged(String parsedName, Map<String, String> db,
                                                Map<String, String[]> lookup) throws Exception {
        Method m = PvaInventoryEditService.class.getDeclaredMethod(
                "projectNameChangedForImport", String.class, Map.class, Map.class);
        m.setAccessible(true);
        return (Boolean) m.invoke(null, parsedName, db, lookup);
    }

    private static boolean invokeHasChanges(Map<String, String> parsed, Map<String, String> db,
                                            Map<String, String[]> lookup) throws Exception {
        Method m = PvaInventoryEditService.class.getDeclaredMethod(
                "hasEditableFieldChanges", Map.class, Map.class, Map.class);
        m.setAccessible(true);
        return (Boolean) m.invoke(null, parsed, db, lookup);
    }
}
