package com.pva.service;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

    @Test
    void snapImport_updatesOnlyEditedYellowColumn_notDerivedProject() throws Exception {
        Map<String, String[]> lookup = new HashMap<>();
        lookup.put("PIC Wafer Qual", new String[]{"PIC Wafer Qual", "500000-8"});
        lookup.put("500000-8", new String[]{"PIC Wafer Qual", "500000-8"});
        lookup.put("TEST", new String[]{"TEST", "5012345"});

        Map<String, String> db = new LinkedHashMap<>();
        db.put("ProjectName", "");
        db.put("ProjectNo", "");
        db.put("Remark", "");

        Map<String, String> parsed = new LinkedHashMap<>();
        parsed.put("__hasSnap", "1");
        parsed.put("__snap:ProjectName", "PIC Wafer Qual");
        parsed.put("__snap:Remark", "");
        parsed.put("__snap:MaterialBelong", "BOM外");
        parsed.put("__snap:Advice", "");
        parsed.put("__snap:SharedType", "专用");
        parsed.put("__snap:ConsumeRule", "无法消耗");
        parsed.put("__snap:ConsumeRemark", "");
        parsed.put("项目", "PIC Wafer Qual");
        parsed.put("备注", "Test 1");
        parsed.put("物料归属", "BOM外");
        parsed.put("公用/专用", "专用");
        parsed.put("消耗规则", "无法消耗");

        Map<String, Object> fields = invokeCollect(parsed, db, lookup);
        assertEquals(1, fields.size());
        assertEquals("Test 1", fields.get("Remark"));
        assertFalse(fields.containsKey("ProjectName"));

        parsed.put("项目", "TEST");
        parsed.put("__snap:ProjectName", "PIC Wafer Qual");
        fields = invokeCollect(parsed, db, lookup);
        assertEquals("TEST", fields.get("ProjectName"));
        assertEquals("Test 1", fields.get("Remark"));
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

    @SuppressWarnings("unchecked")
    private static Map<String, Object> invokeCollect(Map<String, String> parsed, Map<String, String> db,
                                                     Map<String, String[]> lookup) throws Exception {
        Method m = PvaInventoryEditService.class.getDeclaredMethod(
                "collectChangedEditableFields", Map.class, Map.class, Map.class);
        m.setAccessible(true);
        return (Map<String, Object>) m.invoke(null, parsed, db, lookup);
    }
}
