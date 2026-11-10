package com.pva.proddemand;

import com.pva.service.PvaProdDemandPlanService;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@SpringBootTest
class PpFullExportCircularRefTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PvaProdDemandPlanService planService;

    @Test
    void fullExport_hasNoObviousCircularMonthSum() throws Exception {
        Map<String, Object> row = jdbcTemplate.queryForList(
                "SELECT TOP 1 UploadUser, VersionNo FROM dbo.PP_ProdDetail ORDER BY UploadTime DESC").stream()
                .findFirst().orElse(null);
        assumeTrue(row != null);
        String user = String.valueOf(row.get("UploadUser")).trim();
        String ver = String.valueOf(row.get("VersionNo")).trim();
        byte[] bytes = planService.exportExcel(user, ver, null, null, "full");
        assumeTrue(bytes != null && bytes.length > 10_000);
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            List<String> hits = PpExportCircularRefScan.findSuspiciousFormulas(wb);
            assertTrue(hits.isEmpty(), "circular-like formulas: " + String.join("; ", hits));
        }
    }
}
