package com.pva.service;

import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("dev")
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class QuarterlyReportPackBuilderQ1Test {

    @Autowired
    private QuarterlyReportService quarterlyReportService;

    @Autowired
    private QuarterlyReportSummarySeeder seeder;

    @Test
    @Order(1)
    void reseedQ1ForPack() {
        seeder.reseedQ1Ppt("202603");
    }

    @Test
    @Order(2)
    void q1FeeGroupsFromDb() {
        Map<String, Object> pack = quarterlyReportService.reportPack(2026, "q1");
        @SuppressWarnings("unchecked")
        Map<String, Object> fee = (Map<String, Object>) pack.get("fee");
        assertEquals("1~3月", fee.get("monthRange"));
        assertEquals(5402L, ((Number) fee.get("actual")).longValue());
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> groups = (List<Map<String, Object>>) fee.get("groups");
        assertTrue(groups.size() >= 4);
        assertEquals(23, groups.get(0).get("rate"));
        assertEquals("1.6T&0.8T", groups.get(0).get("name"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> bars = (List<Map<String, Object>>) fee.get("projectBars");
        assertTrue(bars.size() >= 4, "项目分布应来自 PPT 图 image15");
        assertEquals(89, bars.get(0).get("top4"));
        assertEquals(3340L, ((Number) bars.get(0).get("total")).longValue());
    }
}
