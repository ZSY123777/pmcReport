package com.poi.menu;

import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MenuConfigPageKeyExtractorTest {

    @Test
    void extractsPageKeyOrIdFromMenuJson() {
        String json = "{"
                + "\"groups\":[{\"sections\":[{\"items\":["
                + "{\"id\":\"pvaArrivalPlanBitable\",\"label\":\"到料计划\",\"desc\":\"x\"},"
                + "{\"id\":\"foo\",\"pageKey\":\"customPage\",\"label\":\"y\",\"custom\":true}"
                + "]}]}]}";
        Set<String> keys = MenuConfigPageKeyExtractor.fromConfigJson(json);
        assertTrue(keys.contains("pvaArrivalPlanBitable"));
        assertTrue(keys.contains("customPage"));
        assertEquals(2, keys.size());
    }
}