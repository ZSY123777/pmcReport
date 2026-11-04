package com.pva.service;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ProjectRollupKeyTest {

    @Test
    void tbdUsesProjectNoPlusDisplayName() throws Exception {
        Method m = PvaWorkbookLogic.class.getDeclaredMethod(
                "projectRollupKey", Map.class, String.class);
        m.setAccessible(true);
        Map<String, String> project = new HashMap<String, String>();
        project.put("projectNo", "TBD");
        project.put("name", "1.6T OSFP AOC(TRO)");
        assertEquals("TBD:1.6T OSFP AOC(TRO)", m.invoke(null, project, "1.6T OSFP AOC(TRO)"));
        project.put("name", "0.8T QDD112 LR4-LWDM");
        assertEquals("TBD:0.8T QDD112 LR4-LWDM", m.invoke(null, project, "0.8T QDD112 LR4-LWDM"));
    }

    @Test
    void normalProjectNoUnchanged() throws Exception {
        Method m = PvaWorkbookLogic.class.getDeclaredMethod(
                "projectRollupKey", Map.class, String.class);
        m.setAccessible(true);
        Map<String, String> project = new HashMap<String, String>();
        project.put("projectNo", "500603-1");
        project.put("name", "8x200G OSFP224 2xFR4,Siph");
        assertEquals("500603-1", m.invoke(null, project, "8x200G OSFP224 2xFR4,Siph"));
    }
}
