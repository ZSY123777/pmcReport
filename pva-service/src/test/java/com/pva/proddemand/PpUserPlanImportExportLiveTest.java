package com.pva.proddemand;

import com.pva.excel.PvaExcelBytes;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 用户「2026投产需求计划*.xlsx」导入 → 导出格式与行数校验（需 dev 库）。
 */
@SpringBootTest
class PpUserPlanImportExportLiveTest {

    private static final Path USER_XLSX = Path.of(System.getProperty("user.home"), "Downloads",
            "2026投产需求计划10.8.xlsx");
    private static final String UPLOAD_USER = "pp-live-test";

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private PpUploadTemplateStore templateStore;
    @Autowired
    private PpBundledTemplate bundledTemplate;

    @Test
    @Timeout(value = 20, unit = TimeUnit.MINUTES)
    void importThenExport_layoutAndTiming() throws Exception {
        assumeTrue(Files.isRegularFile(USER_XLSX), "missing " + USER_XLSX);

        long tImport0 = System.currentTimeMillis();
        Map<String, Object> imp;
        try (InputStream in = PvaExcelBytes.openExcelStream(USER_XLSX)) {
            imp = new PpProdDemandImporter(jdbcTemplate).importWorkbook(in, UPLOAD_USER);
        }
        String versionNo = String.valueOf(imp.get("versionNo"));
        templateStore.save(USER_XLSX.toFile(), UPLOAD_USER, versionNo);
        long importMs = System.currentTimeMillis() - tImport0;
        System.out.println("import result: " + imp);
        System.out.println("import elapsedMs=" + importMs);

        int detailRows = ((Number) imp.get("PP_ProdDetail")).intValue();
        int yieldRows = ((Number) imp.get("PP_Yield")).intValue();
        assertTrue(detailRows > 0, "PP_ProdDetail cells");
        assertTrue(yieldRows > 0, "PP_Yield cells");

        Integer distinctDetail = jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT RowNo) FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=?",
                Integer.class, UPLOAD_USER, versionNo);
        Integer distinctYield = jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT RowNo) FROM dbo.PP_Yield WHERE UploadUser=? AND VersionNo=?",
                Integer.class, UPLOAD_USER, versionNo);
        System.out.println("distinct detail rows=" + distinctDetail + " yield rows=" + distinctYield);
        assertTrue(distinctDetail != null && distinctDetail > 100, "expect many detail rows (incl. filtered-hidden)");
        assertTrue(distinctYield != null && distinctYield > 100, "expect many yield rows");

        long tExport0 = System.currentTimeMillis();
        byte[] exported = new PpProdDemandExporter(jdbcTemplate, templateStore, bundledTemplate)
                .export(UPLOAD_USER, versionNo);
        long exportMs = System.currentTimeMillis() - tExport0;
        System.out.println("export bytes=" + exported.length + " exportMs=" + exportMs);
        assertTrue(exportMs < 300_000, "export should finish within 5 minutes, was " + exportMs + "ms");
        PpExportWorkbookAssertions.assertFullExport(exported);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(exported))) {
            Sheet detail = findSheet(wb, "投产明细", "填写");
            assertNotNull(detail);
            Row header = detail.getRow(2);
            PpSheetLayout layout = PpSheetLayout.forYieldOrDetailHeader(header);
            assertEquals(2, layout.pcCol, "exported detail PC column should match 2026 template (col C)");

            int dataRow = 4;
            Row r4 = detail.getRow(dataRow - 1);
            assertNotNull(r4);
            String item = cellText(r4, layout.itemCol);
            String pc = cellText(r4, layout.pcCol);
            System.out.println("export row4 pc=" + pc + " item=" + item);
            assertTrue(!pc.isEmpty(), "row4 PC filled");
            assertTrue(!item.isEmpty(), "row4 Item filled");

            int mergesInData = 0;
            for (int i = 0; i < detail.getNumMergedRegions(); i++) {
                org.apache.poi.ss.util.CellRangeAddress region = detail.getMergedRegion(i);
                if (region.getFirstRow() >= 3 && region.getFirstColumn() <= layout.metaMergeColEnd0()) {
                    mergesInData++;
                }
            }
            System.out.println("detail data-area vertical meta merges=" + mergesInData);
            assertTrue(mergesInData > 0, "detail should merge PC~priority within each process block");
        }

        PpProdDemandImporter importer = new PpProdDemandImporter(jdbcTemplate);
        java.nio.file.Path exportFile = java.nio.file.Files.createTempFile("pp-parity-export-", ".xlsx");
        java.nio.file.Files.write(exportFile, exported);

        java.util.Map<PpPlanDataParitySupport.CellKey, java.math.BigDecimal> uploadYield =
                PpPlanDataParitySupport.snapshotYield(USER_XLSX, importer);
        java.util.Map<PpPlanDataParitySupport.CellKey, java.math.BigDecimal> dbYield =
                PpPlanDataParitySupport.loadYieldFromDb(jdbcTemplate, UPLOAD_USER, versionNo);
        java.util.Map<PpPlanDataParitySupport.CellKey, java.math.BigDecimal> exportYield =
                PpPlanDataParitySupport.snapshotYield(exportFile, importer);
        PpPlanDataParitySupport.ParityReport yUploadDb =
                PpPlanDataParitySupport.compare("yield upload→db", uploadYield, dbYield);
        PpPlanDataParitySupport.ParityReport yDbExport =
                PpPlanDataParitySupport.compare("yield db→export", dbYield, exportYield);
        System.out.println(yUploadDb);
        System.out.println(yDbExport);

        java.util.Map<String, java.math.BigDecimal> uploadDetail = PpPlanDataParitySupport.snapshotDetailByIdentity(
                USER_XLSX, importer, false);
        java.util.Map<String, java.math.BigDecimal> dbDetail =
                PpPlanDataParitySupport.detailDbByIdentity(jdbcTemplate, UPLOAD_USER, versionNo);
        java.util.Map<String, java.math.BigDecimal> exportDetail = PpPlanDataParitySupport.snapshotDetailByIdentity(
                exportFile, importer, true);
        PpPlanDataParitySupport.ParityReport dUploadDb =
                PpPlanDataParitySupport.compare("detail upload→db", uploadDetail, dbDetail);
        PpPlanDataParitySupport.ParityReport dDbExport =
                PpPlanDataParitySupport.compare("detail db→export", dbDetail, exportDetail);
        System.out.println(dUploadDb);
        System.out.println(dDbExport);

        assertTrue(yDbExport.ok(0.002, 5),
                "export yield should match DB; report=\n" + yDbExport);
        java.util.Map<String, java.math.BigDecimal> uploadWeek = PpPlanDataParitySupport.snapshotDetailWeekByIdentity(
                USER_XLSX, importer, false);
        java.util.Map<String, java.math.BigDecimal> dbWeek =
                PpPlanDataParitySupport.detailDbWeekByIdentity(jdbcTemplate, UPLOAD_USER, versionNo);
        java.util.Map<String, java.math.BigDecimal> exportWeek = PpPlanDataParitySupport.snapshotDetailWeekByIdentity(
                exportFile, importer, true);
        PpPlanDataParitySupport.ParityReport wUploadDb =
                PpPlanDataParitySupport.compare("detail week upload→db", uploadWeek, dbWeek);
        PpPlanDataParitySupport.ParityReport wDbExport =
                PpPlanDataParitySupport.compare("detail week db→export", dbWeek, exportWeek);
        System.out.println(wUploadDb);
        System.out.println(wDbExport);

        assertTrue(yUploadDb.ok(0.001, 0),
                "import yield vs upload; report=\n" + yUploadDb);
        assertTrue(yDbExport.ok(0.001, 0),
                "export yield vs db; report=\n" + yDbExport);
        if (!wDbExport.ok(0.002, 5)) {
            System.out.println("WARN detail week db→export: " + wDbExport);
        }
        if (!wUploadDb.ok(0.002, 5)) {
            System.out.println("NOTE detail week upload→db (formula/cache vs import): " + wUploadDb);
        }
        System.out.println("(all columns incl. Total) upload→db: " + dUploadDb);
        System.out.println("(all columns incl. Total) db→export: " + dDbExport);

        java.nio.file.Files.deleteIfExists(exportFile);

        jdbcTemplate.update("DELETE FROM dbo.PP_BetaRamp WHERE UploadUser=?", UPLOAD_USER);
        jdbcTemplate.update("DELETE FROM dbo.PP_Yield WHERE UploadUser=?", UPLOAD_USER);
        jdbcTemplate.update("DELETE FROM dbo.PP_ProdDetail WHERE UploadUser=?", UPLOAD_USER);
    }

    /** 库内已有 pp-live-test 数据时只测导出耗时（模版已标准化后应明显快于首次）。 */
    @Test
    @Timeout(value = 10, unit = TimeUnit.MINUTES)
    void exportOnly_timingWhenDataExists() throws Exception {
        List<String> versions = jdbcTemplate.queryForList(
                "SELECT DISTINCT TOP 1 VersionNo FROM dbo.PP_ProdDetail WHERE UploadUser=? ORDER BY VersionNo DESC",
                String.class, UPLOAD_USER);
        assumeTrue(versions != null && !versions.isEmpty(), "no pp-live-test data; run import test first");
        String versionNo = versions.get(0);
        assumeTrue(PvaExcelBytes.hasZipMagicOnDisk(
                templateStore.exportTemplatePath(UPLOAD_USER, versionNo, bundledTemplate)),
                "upload template must be plain zip on disk");
        templateStore.trimStoredTemplate(UPLOAD_USER, versionNo, jdbcTemplate);

        long t0 = System.currentTimeMillis();
        byte[] exported = new PpProdDemandExporter(jdbcTemplate, templateStore, bundledTemplate)
                .export(UPLOAD_USER, versionNo);
        long exportMs = System.currentTimeMillis() - t0;
        System.out.println("exportOnly version=" + versionNo + " bytes=" + exported.length + " exportMs=" + exportMs);
        assertTrue(exportMs < 300_000, "export should finish within 5 minutes, was " + exportMs + "ms");
        PpExportWorkbookAssertions.assertFullExport(exported);
    }

    private static Sheet findSheet(Workbook wb, String must, String also) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            String name = wb.getSheetName(i);
            if (name != null && name.contains(must) && (also == null || name.contains(also))) {
                return wb.getSheetAt(i);
            }
        }
        return null;
    }

    private static String cellText(Row row, int col0) {
        if (row == null || row.getCell(col0) == null) {
            return "";
        }
        return com.pva.excel.CellValues.rawCellText(row.getCell(col0)).trim();
    }
}
