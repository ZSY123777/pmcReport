package com.pva.service;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 运维：清表并重灌 PPT 六页样例。执行：
 * mvn test -Dtest=QuarterlyReportSummaryClearAndSeedTest#clearAndSeedAllVersions
 */
@SpringBootTest
@ActiveProfiles("dev")
class QuarterlyReportSummaryClearAndSeedTest {

    @Autowired
    @Qualifier("jdbcTemplate")
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private QuarterlyReportSummarySeeder seeder;

    @Test
    void clearAndSeedAllVersions() {
        jdbcTemplate.update("DELETE FROM dbo.PVA_QuarterlyReportSummary");
        int n = 0;
        n += seeder.reseedQ1Ppt("202603");
        n += seeder.reseedQ2Ppt("202606");
        n += seeder.seedIfEmpty("202609");
        n += seeder.seedIfEmpty("202612");
        Integer total = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM dbo.PVA_QuarterlyReportSummary", Integer.class);
        assertTrue(n > 0, "expected rows inserted, got insert count " + n);
        assertTrue(total != null && total >= QuarterlyReportSummarySeeder.MIN_ROWS_COMPLETE,
                "row count after seed: " + total);
    }
}
