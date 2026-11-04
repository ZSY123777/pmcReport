package com.pva.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("dev")
class QuarterlyReportPackBuilderQ608Test {

    @Autowired
    private QuarterlyReportService quarterlyReportService;

    @Autowired
    private QuarterlyReportSummarySeeder seeder;

    @Test
    void q3Pack_readsBudgetUsageFrom202608() {
        seeder.reseedAug8Ppt("202608");
        Map<String, Object> pack = quarterlyReportService.reportPack(2026, "q3");
        Map<String, Object> fee = (Map<String, Object>) pack.get("fee");
        List<Map<String, Object>> groups = (List<Map<String, Object>>) fee.get("groups");
        assertTrue(groups.size() >= 4, "groups=" + groups.size());
        assertEquals("202608", pack.get("versionNo"));
        assertEquals(75, groups.stream()
                .filter(g -> "1.6T&0.8T".equals(g.get("name")))
                .findFirst()
                .orElseThrow()
                .get("rate"));
    }
}
