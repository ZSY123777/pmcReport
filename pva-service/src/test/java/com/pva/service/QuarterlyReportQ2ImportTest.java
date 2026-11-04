package com.pva.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("dev")
class QuarterlyReportQ2ImportTest {

    @Autowired
    private QuarterlyReportSummarySeeder seeder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void importQ2PptTo202606() {
        int inserted = seeder.reseedQ2Ppt("202606");
        Integer cnt = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM dbo.PVA_QuarterlyReportSummary WHERE VersionNo = N'202606'",
                Integer.class);
        assertTrue(inserted > 100, "inserted=" + inserted);
        assertTrue(cnt != null && cnt > 100, "db count=" + cnt);
    }
}
