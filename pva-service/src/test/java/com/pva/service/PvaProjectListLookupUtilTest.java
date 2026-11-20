package com.pva.service;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class PvaProjectListLookupUtilTest {

    @Test
    void validateKnownProjectName_allowsEmpty() {
        assertNull(PvaProjectListLookupUtil.validateKnownProjectName("", new HashMap<>()));
        assertNull(PvaProjectListLookupUtil.validateKnownProjectName("  ", new HashMap<>()));
    }

    @Test
    void validateKnownProjectName_matchesLookup() {
        Map<String, String[]> lookup = new HashMap<>();
        lookup.put("DSP套片".toUpperCase(), new String[]{"DSP套片", "P001"});
        assertNull(PvaProjectListLookupUtil.validateKnownProjectName("DSP套片", lookup));
        assertEquals("项目名称「乱写项目」不在项目清单内",
                PvaProjectListLookupUtil.validateKnownProjectName("乱写项目", lookup));
    }
}
