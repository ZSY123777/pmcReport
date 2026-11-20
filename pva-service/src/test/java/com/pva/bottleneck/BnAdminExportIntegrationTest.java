package com.pva.bottleneck;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * admin 全量瓶颈导出 + OOXML 自检（连 dev 库）。
 */
@SpringBootTest
class BnAdminExportIntegrationTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @Timeout(value = 15, unit = TimeUnit.MINUTES)
    void exportAdminWritesValidXlsx() throws Exception {
        long t0 = System.currentTimeMillis();
        byte[] bytes = new BottleneckStyledExporter(jdbcTemplate).export("admin");
        long totalMs = System.currentTimeMillis() - t0;

        Path out = Path.of("target", "bn-admin-export.xlsx");
        Files.createDirectories(out.getParent());
        Files.write(out, bytes);

        System.out.println("=== admin export ===");
        System.out.println("bytes=" + bytes.length);
        System.out.println("totalMs=" + totalMs);
        System.out.println("zipMs=" + BnExportSession.finishZipInjectMs());
        System.out.println("formulaCount=" + BnExportSession.lastFormulaCount());
        System.out.println("out=" + out.toAbsolutePath());

        assertTrue(bytes.length > 1_000_000, "export too small");
        assertTrue(!BnZipXlsxFinisher.containsCalcChain(bytes));
        assertFormulaSheetsHealthy(bytes);
    }

    private static void assertFormulaSheetsHealthy(byte[] zipBytes) throws Exception {
        try (java.util.zip.ZipInputStream zis = new java.util.zip.ZipInputStream(
                new java.io.ByteArrayInputStream(zipBytes))) {
            java.util.zip.ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                String name = e.getName();
                if (!name.startsWith("xl/worksheets/sheet") || !name.endsWith(".xml")) {
                    continue;
                }
                String sheetNum = name.replace("xl/worksheets/sheet", "").replace(".xml", "");
                int n;
                try {
                    n = Integer.parseInt(sheetNum);
                } catch (NumberFormatException ex) {
                    continue;
                }
                if (n < 10) {
                    continue;
                }
                String xml = new String(zis.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
                assertTrue(!xml.contains("<f/>"), "empty formula in " + name);
                assertTrue(!xml.contains("t=\"normal\""), "t=normal formula in " + name);
                assertTrue(!xml.contains("<f t=\"normal\">"), "legacy normal formula tag in " + name);
                assertTrue(!xml.contains("t=\"shared\""), "shared formula in " + name);
                assertTrue(!xml.contains("si=\""), "si= in " + name);
                assertTrue(xml.contains("<f"), "no formulas in " + name);
                assertTrue(xml.contains("</f><v>"), "formula cells missing cached <v> in " + name);
                assertTrue(!xml.contains("cm=\"1\""), "unexpected cm=1 in " + name);
            }
        }
    }
}