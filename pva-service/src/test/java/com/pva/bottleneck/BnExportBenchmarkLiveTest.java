package com.pva.bottleneck;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 真实库瓶颈全量导出耗时（dev 数据源）。仅本地诊断用。
 */
@SpringBootTest
class BnExportBenchmarkLiveTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @Timeout(value = 2, unit = TimeUnit.MINUTES)
    void exportFullWorkbookTiming() throws Exception {
        String user = resolveUploadUser();
        assumeTrue(user != null && !user.isBlank(), "no BN data user in DB");

        long t0 = System.currentTimeMillis();
        byte[] bytes = new BottleneckStyledExporter(jdbcTemplate).export(user.trim());
        long totalMs = System.currentTimeMillis() - t0;

        Path out = Path.of("target", "bn-export-benchmark.xlsx");
        Files.createDirectories(out.getParent());
        Files.write(out, bytes);

        System.out.println("=== BN export benchmark ===");
        System.out.println("uploadUser=" + user);
        System.out.println("bytes=" + bytes.length);
        System.out.println("totalMs=" + totalMs);
        System.out.println("fillMs=" + BnExportSession.fillMs());
        System.out.println("rawSheetsMs=" + BnExportSession.rawSheetsMs());
        System.out.println("integrateWriteMs=" + BnExportSession.integrateWriteMs());
        System.out.println("poiWriteMs=" + BnExportSession.finishPoiWriteMs());
        System.out.println("zipInjectMs=" + BnExportSession.finishZipInjectMs());
        System.out.println("out=" + out.toAbsolutePath());

        assertTrue(bytes.length > 50_000, "export too small");
        assertTrue(totalMs < 60_000, "export too slow: " + totalMs + "ms (target <60s)");
    }

    private String resolveUploadUser() {
        try {
            List<String> fromActive = jdbcTemplate.queryForList(
                    "SELECT TOP 1 UploadUser FROM dbo.BN_ImportActive ORDER BY UpdatedAt DESC",
                    String.class);
            if (!fromActive.isEmpty() && fromActive.get(0) != null) {
                return fromActive.get(0);
            }
        } catch (Exception ignored) {
            // table missing
        }
        List<String> fromPlan = jdbcTemplate.queryForList(
                "SELECT TOP 1 UploadUser FROM dbo.BN_ProdPlan GROUP BY UploadUser ORDER BY COUNT(*) DESC",
                String.class);
        return fromPlan.isEmpty() ? null : fromPlan.get(0);
    }
}
