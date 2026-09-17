package com.pva.service;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class PvaBomTop1ResolveTest {

    @Test
    void prefersProjectSpecificTop1OverGlobal() throws Exception {
        Object lookup = newLookup();
        putTop1(lookup, "byMaterial", "MAT1",
                top1("GLOBAL_MODEL", "G1", 100));
        putTop1(lookup, "byMaterialProject", "MAT1\u001FP100",
                top1("PROJECT_MODEL", "P1", 10));

        Object hit = resolve(lookup, "MAT1", "P100", "项目A");
        assertNotNull(hit);
        assertEquals("PROJECT_MODEL", model(hit));
    }

    @Test
    void fallsBackToMaterialWhenProjectMissing() throws Exception {
        Object lookup = newLookup();
        putTop1(lookup, "byMaterial", "MAT2",
                top1("GLOBAL_MODEL", "G1", 5));

        Object hit = resolve(lookup, "MAT2", "P999", "不存在");
        assertNotNull(hit);
        assertEquals("GLOBAL_MODEL", model(hit));
    }

    private static Object newLookup() throws Exception {
        Class<?> lookupClass = Class.forName("com.pva.service.PvaReportService$BomTop1Lookup");
        Constructor<?> ctor = lookupClass.getDeclaredConstructor();
        ctor.setAccessible(true);
        return ctor.newInstance();
    }

    private static Object top1(String model, String group, int demand) throws Exception {
        Class<?> infoClass = Class.forName("com.pva.service.PvaReportService$BomTop1Info");
        Constructor<?> ctor = infoClass.getDeclaredConstructor(String.class, String.class, BigDecimal.class);
        ctor.setAccessible(true);
        return ctor.newInstance(model, group, BigDecimal.valueOf(demand));
    }

    private static void putTop1(Object lookup, String fieldName, String key, Object value) throws Exception {
        Field field = lookup.getClass().getDeclaredField(fieldName);
        field.setAccessible(true);
        Map<String, Object> map = (Map<String, Object>) field.get(lookup);
        if (map == null) {
            map = new HashMap<String, Object>();
            field.set(lookup, map);
        }
        map.put(key, value);
    }

    private static Object resolve(Object lookup, String material, String projectNo, String projectName)
            throws Exception {
        Method method = PvaReportService.class.getDeclaredMethod(
                "resolveBomTop1",
                lookup.getClass(), String.class, String.class, String.class);
        method.setAccessible(true);
        return method.invoke(null, lookup, material, projectNo, projectName);
    }

    private static String model(Object top1) throws Exception {
        Field field = top1.getClass().getDeclaredField("model");
        field.setAccessible(true);
        return (String) field.get(top1);
    }
}
