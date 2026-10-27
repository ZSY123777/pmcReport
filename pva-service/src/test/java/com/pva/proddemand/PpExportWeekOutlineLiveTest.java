package com.pva.proddemand;

import com.pva.service.PvaProdDemandPlanService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@SpringBootTest
class PpExportWeekOutlineLiveTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PvaProdDemandPlanService planService;

    @Test
    void fullExport_collapsesYieldAndDetailBeforeLastWeek() throws Exception {
        Map<String, Object> row = jdbcTemplate.queryForList(
                "SELECT TOP 1 UploadUser, VersionNo FROM dbo.PP_ProdDetail ORDER BY UploadTime DESC").stream()
                .findFirst().orElse(null);
        assumeTrue(row != null);
        String user = String.valueOf(row.get("UploadUser")).trim();
        String ver = String.valueOf(row.get("VersionNo")).trim();
        byte[] bytes = planService.exportExcel(user, ver, null, "full");
        assumeTrue(bytes != null && bytes.length > 10_000);
        int collapsed = PpExportWeekOutline.countCollapsedTargets(bytes);
        assertTrue(collapsed >= 2, "良率和投产明细都应折叠上周之前的周列, actual=" + collapsed);
        String all = sheetXmlBlob(bytes);
        assertTrue(all.contains("SUMIFS(") && all.contains("投产明细"),
                "总结周列应写成对投产明细的 SUMIFS");
        assertTrue(all.contains("MATCH($B") && all.contains("良率!$A:$A") && all.contains("OFFSET("),
                "Plan Output 应按原始表写出 OFFSET+辅助列 MATCH");
        assertTrue(all.contains("min=\"4\" max=\"4\"") && all.contains("hidden=\"1\""),
                "投产明细 D 列应直接隐藏");
    }

    private static String sheetXmlBlob(byte[] xlsx) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (ZipInputStream zis = new ZipInputStream(new java.io.ByteArrayInputStream(xlsx))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if (e.getName().startsWith("xl/worksheets/sheet") && e.getName().endsWith(".xml")) {
                    sb.append(new String(zis.readAllBytes(), StandardCharsets.UTF_8));
                }
            }
        }
        return sb.toString();
    }
}
