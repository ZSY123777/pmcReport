package com.pva.proddemand;

import com.pva.excel.PvaExcelBytes;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 用户 Downloads「测试20261022.xlsx」导入/导出 parity（一次性诊断）。
 * mvn -DskipTests=false -Dtest=PpTest20261022ImportOnce test
 */
@SpringBootTest
class PpTest20261022ImportOnce {

    private static final Path USER_XLSX = Path.of(System.getProperty("user.home"), "Downloads", "测试20261022.xlsx");
    private static final String UPLOAD_USER = "pp-live-test";
    private static final String VERSION = "202610W4";

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private PpUploadTemplateStore templateStore;
    @Autowired
    private PpBundledTemplate bundledTemplate;

    @Test
    @Timeout(value = 25, unit = TimeUnit.MINUTES)
    void importExportParity() throws Exception {
        assumeTrue(Files.isRegularFile(USER_XLSX), "missing " + USER_XLSX);

        jdbcTemplate.update("DELETE FROM dbo.PP_BetaRamp WHERE UploadUser=? AND VersionNo=?", UPLOAD_USER, VERSION);
        jdbcTemplate.update("DELETE FROM dbo.PP_Yield WHERE UploadUser=? AND VersionNo=?", UPLOAD_USER, VERSION);
        jdbcTemplate.update("DELETE FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=?", UPLOAD_USER, VERSION);

        Map<String, Object> imp;
        try (InputStream in = PvaExcelBytes.openExcelStream(USER_XLSX)) {
            imp = new PpProdDemandImporter(jdbcTemplate).importWorkbook(in, UPLOAD_USER, VERSION);
        }
        System.out.println("import: " + imp);
        templateStore.save(USER_XLSX.toFile(), UPLOAD_USER, VERSION);

        PpProdDemandImporter importer = new PpProdDemandImporter(jdbcTemplate);
        Map<String, java.math.BigDecimal> uploadWeek = PpPlanDataParitySupport.snapshotDetailWeekByIdentity(
                USER_XLSX, importer, false);
        Map<String, java.math.BigDecimal> dbWeek =
                PpPlanDataParitySupport.detailDbWeekByIdentity(jdbcTemplate, UPLOAD_USER, VERSION);
        PpPlanDataParitySupport.ParityReport wUploadDb =
                PpPlanDataParitySupport.compare("detail week upload→db", uploadWeek, dbWeek);
        System.out.println(wUploadDb);

        Integer badKind = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=? AND PeriodKind<>N'WEEK'",
                Integer.class, UPLOAD_USER, VERSION);
        System.out.println("non-WEEK period rows in DB: " + badKind);

        java.util.List<Map<String, Object>> riMissing = jdbcTemplate.queryForList(
                "SELECT TOP 30 d.Item, d.PeriodDate, d.QtyValue, d.PeriodColNo "
                        + "FROM dbo.PP_ProdDetail d "
                        + "WHERE d.UploadUser=? AND d.VersionNo=? AND d.Item LIKE N'%Real Input%' "
                        + "ORDER BY d.RowNo, d.PeriodDate",
                UPLOAD_USER, VERSION);
        System.out.println("Real Input DB sample rows: " + riMissing.size());
        riMissing.forEach(System.out::println);

        byte[] exported = new PpProdDemandExporter(jdbcTemplate, templateStore, bundledTemplate)
                .export(UPLOAD_USER, VERSION);
        Path exportFile = Files.createTempFile("pp-test1022-export-", ".xlsx");
        Files.write(exportFile, exported);
        System.out.println("export -> " + exportFile);

        Map<String, java.math.BigDecimal> exportWeek = PpPlanDataParitySupport.snapshotDetailWeekByIdentity(
                exportFile, importer, true);
        PpPlanDataParitySupport.ParityReport wDbExport =
                PpPlanDataParitySupport.compare("detail week db→export", dbWeek, exportWeek);
        System.out.println(wDbExport);
    }
}
