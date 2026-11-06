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
        assertEquals("Test 1", fields.get("Remark"));
        assertEquals("PIC Wafer Qual", fields.get("ProjectName"));
        assertTrue(fields.containsKey("MaterialBelong"));
        assertTrue(fields.containsKey("SharedType"));
        assertTrue(fields.containsKey("ConsumeRule"));

        parsed.put("项目", "TEST");
        parsed.put("__snap:ProjectName", "PIC Wafer Qual");
        fields = invokeCollect(parsed, db, lookup);
        assertEquals("TEST", fields.get("ProjectName"));
        assertEquals("Test 1", fields.get("Remark"));
    }

    @Test
    void exportMarkAll_persistsBlankDbWhenDisplayHasRemark() {
        Map<String, String> raw = new LinkedHashMap<>();
        raw.put("Remark", "");
        raw.put("ConsumeRemark", "");

        Map<String, Object> enriched = new LinkedHashMap<>();
        enriched.put("Remark", "往月带出的备注");
        enriched.put("ConsumeRemark", "");

        Map<String, Object> fields = PvaInventoryEditService.buildExportMarkAllYellowFields(raw, enriched);
        assertEquals("往月带出的备注", fields.get("Remark"));
        assertFalse(fields.containsKey("ConsumeRemark"));
    }

    @Test
    void macroImport_mergesDisplayRemarkWhenOnlyProjectInPayload() {
        Map<String, String> rawDb = new LinkedHashMap<>();
        rawDb.put("ProjectName", "");
        rawDb.put("Remark", "");

        Map<String, Object> enriched = new LinkedHashMap<>();
        enriched.put("ProjectName", "PIC Wafer Qual");
        enriched.put("Remark", "往月备注");

        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("ProjectName", "TEST");

        Map<String, Object> gap = PvaInventoryEditService.buildDisplayPersistFields(rawDb, enriched);
        for (Map.Entry<String, Object> entry : gap.entrySet()) {
            fields.putIfAbsent(entry.getKey(), entry.getValue());
        }
        assertEquals("TEST", fields.get("ProjectName"));
        assertEquals("往月备注", fields.get("Remark"));
    }

    @Test
    void macroImport_persistsRemarkWhenPresentInPayloadWithoutSnap() throws Exception {
        Map<String, String[]> lookup = new HashMap<>();

        Map<String, String> db = new LinkedHashMap<>();
        db.put("Remark", "");

        Map<String, String> parsed = new LinkedHashMap<>();
        parsed.put("Plant", "1000");
        parsed.put("MaterialNo", "123");
        parsed.put("StorageLocation", "0001");
        parsed.put("Remark", "用户改的备注");

        Map<String, Object> fields = invokeMacroCollect(parsed, db, lookup);
        assertEquals("用户改的备注", fields.get("Remark"));
        assertEquals(1, fields.size());
    }

    @Test
    void snapImport_persistsYellowWhenDbBlankEvenIfSameAsExportSnap() throws Exception {
        Map<String, String[]> lookup = new HashMap<>();
        lookup.put("PIC Wafer Qual", new String[]{"PIC Wafer Qual", "500000-8"});

        Map<String, String> db = new LinkedHashMap<>();
        db.put("ProjectName", "");
        db.put("ProjectNo", "");
        db.put("Remark", "");
        db.put("SharedType", "");

        Map<String, String> parsed = new LinkedHashMap<>();
        parsed.put("__hasSnap", "1");
        parsed.put("__snap:ProjectName", "PIC Wafer Qual");
        parsed.put("__snap:Remark", "往月带出的备注");
        parsed.put("__snap:SharedType", "专用");
        parsed.put("项目", "PIC Wafer Qual");
        parsed.put("备注", "往月带出的备注");
        parsed.put("公用/专用", "专用");

        Map<String, Object> fields = invokeCollect(parsed, db, lookup);
        assertEquals("往月带出的备注", fields.get("Remark"));
        assertEquals("PIC Wafer Qual", fields.get("ProjectName"));
        assertEquals("专用", fields.get("SharedType"));
        assertTrue(invokeHasChanges(parsed, db, lookup));
    }

    @Test
    void excelImport_writesEveryYellowColumnIncludingMatchedProject() throws Exception {
        Map<String, String> parsed = new LinkedHashMap<>();
        parsed.put("__hasSnap", "1");
        parsed.put("__snap:ProjectName", "1.6T OSFP224 VM8 OB Assemble");
        parsed.put("__snap:SharedType", "公用");
        parsed.put("项目", "1.6T OSFP224 VM8 OB Assemble");
        parsed.put("物料归属", "BOM内");
        parsed.put("处理建议", "继续使用");
        parsed.put("公用/专用", "专用");
        parsed.put("备注", "");
        parsed.put("消耗规则", "缓慢消耗");
        parsed.put("消耗原因备注", "DP 新订单OB消耗计划暂停");

        Map<String, Object> fields = invokeYellow(parsed);
        assertEquals("1.6T OSFP224 VM8 OB Assemble", fields.get("ProjectName"));
        assertEquals("专用", fields.get("SharedType"));
        assertEquals("BOM内", fields.get("MaterialBelong"));
        assertEquals("继续使用", fields.get("Advice"));
        assertEquals("", fields.get("Remark"));
        assertEquals("缓慢消耗", fields.get("ConsumeRule"));
        assertEquals("DP 新订单OB消耗计划暂停", fields.get("ConsumeRemark"));
        assertEquals(7, fields.size());
    }

    @Test
    void excelImport_sameMatchedProjectDoesNotCountAsProjectChange() throws Exception {
        Map<String, String[]> lookup = new HashMap<>();
        lookup.put("1.6T OSFP224 VM8 OB Assemble",
                new String[]{"1.6T OSFP224 VM8 OB Assemble", "500111-1"});
        lookup.put("500111-1", new String[]{"1.6T OSFP224 VM8 OB Assemble", "500111-1"});
        lookup.put("TEST", new String[]{"TEST", "5012345"});

        Map<String, String> same = new LinkedHashMap<>();
        same.put("ProjectName", "1.6T OSFP224 VM8 OB Assemble");
        same.put("ProjectNo", "");
        assertFalse(invokeProjectChanged("1.6T OSFP224 VM8 OB Assemble", same, lookup));

        Map<String, String> changed = new LinkedHashMap<>();
        changed.put("ProjectName", "1.6T OSFP224 VM8 OB Assemble");
        changed.put("ProjectNo", "");
        assertTrue(invokeProjectChanged("TEST", changed, lookup));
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
    private static Map<String, Object> invokeYellow(Map<String, String> parsed) throws Exception {
        Method m = PvaInventoryEditService.class.getDeclaredMethod("collectImportedYellowFields", Map.class);
        m.setAccessible(true);
        return (Map<String, Object>) m.invoke(null, parsed);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> invokeCollect(Map<String, String> parsed, Map<String, String> db,
                                                     Map<String, String[]> lookup) throws Exception {
        Method m = PvaInventoryEditService.class.getDeclaredMethod(
                "collectChangedEditableFields", Map.class, Map.class, Map.class);
        m.setAccessible(true);
        return (Map<String, Object>) m.invoke(null, parsed, db, lookup);
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> invokeMacroCollect(Map<String, String> parsed, Map<String, String> db,
                                                          Map<String, String[]> lookup) throws Exception {
        Method m = PvaInventoryEditService.class.getDeclaredMethod(
                "collectMacroImportFields", Map.class, Map.class, Map.class);
        m.setAccessible(true);
        return (Map<String, Object>) m.invoke(null, parsed, db, lookup);
    }
}
