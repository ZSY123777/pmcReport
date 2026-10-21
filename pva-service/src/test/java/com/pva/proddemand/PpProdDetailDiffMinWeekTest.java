package com.pva.proddemand;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

@SpringBootTest
class PpProdDetailDiffMinWeekTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void compute_rowWeeks_withMinWeek_doesNotThrow() {
        String ver = jdbcTemplate.queryForObject(
                "SELECT TOP 1 VersionNo FROM dbo.PP_ProdDetail ORDER BY VersionNo DESC",
                String.class);
        org.junit.jupiter.api.Assumptions.assumeTrue(ver != null && !ver.isEmpty());
        LocalDate min = PpUploadVersion.weekPeriodStart(ver);
        assertDoesNotThrow(() -> new PpProdDetailDiff(jdbcTemplate).compute(
                null, ver, null, null, PpProdDetailDiff.WeekColumns.ROW_WEEKS, min));
    }
}
