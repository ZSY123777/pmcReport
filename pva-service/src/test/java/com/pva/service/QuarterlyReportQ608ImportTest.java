package com.pva.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest
@ActiveProfiles("dev")
class QuarterlyReportQ608ImportTest {

    @Autowired
    private QuarterlyReportSummarySeeder seeder;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void importAug8PptTo202608() {
        int inserted = seeder.reseedAug8Ppt("202608");
        Integer cnt = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM dbo.PVA_QuarterlyReportSummary WHERE VersionNo = N'202608'",
                Integer.class);
        Integer gaugeRows = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM dbo.PVA_QuarterlyReportSummary WHERE VersionNo = N'202608' "
                        + "AND Title = N'预算使用率' AND ProjectName IS NOT NULL AND LTRIM(RTRIM(ProjectName)) <> N''",
                Integer.class);
        assertTrue(inserted > 80, "inserted=" + inserted);
        assertTrue(cnt != null && cnt > 80, "db count=" + cnt);
        assertTrue(gaugeRows != null && gaugeRows >= 4, "budget gauge rows=" + gaugeRows);
    }
}
