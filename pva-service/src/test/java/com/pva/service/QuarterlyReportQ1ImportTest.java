package com.pva.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("dev")
class QuarterlyReportQ1ImportTest {

    @Autowired
    private QuarterlyReportSummarySeeder seeder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void importQ1PptTo202603() {
        int inserted = seeder.reseedQ1Ppt("202603");
        Integer cnt = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM dbo.PVA_QuarterlyReportSummary WHERE VersionNo = N'202603'",
                Integer.class);
        assertTrue(inserted > 80, "inserted=" + inserted);
        assertTrue(cnt != null && cnt > 80, "db count=" + cnt);
    }
}
