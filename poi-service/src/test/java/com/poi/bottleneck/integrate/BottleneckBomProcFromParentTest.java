package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** BOM 制程公式缓存为 0 时，从 Parent PN 推导制程。 */
class BottleneckBomProcFromParentTest {

    @Test
    void deriveMatchesExcelLetIfs() {
        assertEquals("BOSA", BottleneckExcelUtils.deriveBomProcFromParentPn("260-C8201"));
        assertEquals("COC", BottleneckExcelUtils.deriveBomProcFromParentPn("263-0308-29"));
        assertEquals("CB", BottleneckExcelUtils.deriveBomProcFromParentPn("280-ABCD"));
        assertEquals("Module", BottleneckExcelUtils.deriveBomProcFromParentPn("502-XXXX"));
        assertEquals("504-PCBA1", BottleneckExcelUtils.deriveBomProcFromParentPn("504-PCBA1"));
        assertEquals("OE", BottleneckExcelUtils.deriveBomProcFromParentPn("262-XXXX"));
        assertEquals("", BottleneckExcelUtils.deriveBomProcFromParentPn("999-XXXX"));
    }

    @Test
    void cellBomProcFallsBackWhenCachedZero() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("BOM");
            Row r = sh.createRow(0);
            r.createCell(0).setCellValue(0); // 制程缓存 0
            r.createCell(1).setCellValue("260-C8201"); // Parent PN
            assertEquals("BOSA", BottleneckExcelUtils.cellBomProc(sh, 0, 1, 2));
        }
    }

    @Test
    void resultFileGen11BecomesIntegratable() throws Exception {
        String path = System.getProperty("bn.debug.result", "d:/report/_bn_debug/result_4428.xlsm");
        java.nio.file.Path p = java.nio.file.Path.of(path);
        if (!java.nio.file.Files.isRegularFile(p)) {
            return;
        }
        org.apache.poi.openxml4j.util.ZipSecureFile.setMinInflateRatio(0);
        org.apache.poi.util.IOUtils.setByteArrayMaxOverride(512 * 1024 * 1024);
        try (java.io.InputStream in = java.nio.file.Files.newInputStream(p);
             Workbook wb = org.apache.poi.ss.usermodel.WorkbookFactory.create(in)) {
            BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
            ctx.setWorkbook(wb);
            BottleneckSheetResolver.resolve(ctx);
            BottleneckLayoutEmbedEnsurer.ensureReady(ctx);
            BottleneckLayoutEmbedEnsurer.requireForIntegrate(ctx);
            BottleneckSheetResolver.validateForIntegrate(ctx);
            int[] bomStats = new int[3];
            String bomErr = BottleneckBomAltGroupRunner.run(ctx.getWsBom(), bomStats);
            assertTrue(bomErr == null || bomErr.isEmpty(), bomErr);
            BottleneckColumnMapResolver.prepareAll(ctx);

            BottleneckIntegrateModelRunner runner = new BottleneckIntegrateModelRunner();
            StringBuilder skip = new StringBuilder();
            java.util.List<String> models = runner.prepareIntegratableModels(ctx, skip);
            boolean hasGen11 = models.stream().anyMatch(m -> m != null && m.contains("Gen1.1"));
            assertTrue(hasGen11,
                    "Gen1.1 should be integratable after Parent-PN proc fallback; models="
                            + models + " skip=" + skip);
            assertEquals(4, models.size(), "expected 4 models, got " + models + " skip=" + skip);
        }
    }
}
