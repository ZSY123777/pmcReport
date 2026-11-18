package com.pva.proddemand;

import com.pva.service.PpProdDemandXlsmExporter;
import com.pva.service.PvaProdDemandPlanService;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** 真实库：单 PC「我的导出」可打开、含 Beta/良率/明细。 */
@SpringBootTest
class PpPcExportLiveTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PvaProdDemandPlanService planService;

    @Test
    @Timeout(value = 4, unit = TimeUnit.MINUTES)
    void pcExportOpensAndIncludesSheets() throws Exception {
        ZipSecureFile.setMinInflateRatio(0.001);
        Map<String, Object> row = resolvePcCase();
        assumeTrue(row != null, "no PP_ProdDetail PC row in DB");

        String uploadUser = String.valueOf(row.get("UploadUser")).trim();
        String versionNo = String.valueOf(row.get("VersionNo")).trim();
        String pc = String.valueOf(row.get("PC")).trim();
        assumeTrue(!uploadUser.isEmpty() && !versionNo.isEmpty() && !pc.isEmpty());

        long t0 = System.currentTimeMillis();
        byte[] bytes = planService.exportExcel(pc, versionNo, null, null, "pc");
        long ms = System.currentTimeMillis() - t0;

        assertTrue(bytes.length > 20_000, "export too small: " + bytes.length);
        assertFalse(PpProdDemandXlsmExporter.isMacroEnabledWorkbook(bytes),
                "PC export should be plain xlsx (no macro submit)");

        Path out = Path.of("target", "pp-pc-export-live.xlsx");
        Files.createDirectories(out.getParent());
        Files.write(out, bytes);

        String detailXml = worksheetXml(bytes, "投产明细");
        assertFalse(detailXml.contains("t=\"shared\""), "detail sheet still has shared formulas Excel will strip");
        assertFalse(detailXml.contains("topLeftCell=\"AY"), "detail sheet still opens far from the header");
        java.util.regex.Matcher dim = java.util.regex.Pattern.compile("dimension ref=\"[A-Z]+\\d+:[A-Z]+(\\d+)\"").matcher(detailXml);
        assertTrue(dim.find(), "missing dimension");
        int lastRow = Integer.parseInt(dim.group(1));
        assertTrue(lastRow < 800, "detail sheet still has template empty rows, lastRow=" + lastRow);
        assertTrue(detailXml.contains("<f>"), "detail sheet should contain week/month formulas");

        String yieldXml = worksheetXml(bytes, "良率");
        java.util.regex.Matcher yieldDim = java.util.regex.Pattern.compile("dimension ref=\"[A-Z]+\\d+:[A-Z]+(\\d+)\"")
                .matcher(yieldXml);
        assertTrue(yieldDim.find(), "yield sheet missing dimension");
        int yieldLastRow = Integer.parseInt(yieldDim.group(1));
        assertTrue(yieldLastRow < 400, "yield sheet still has many empty rows, lastRow=" + yieldLastRow);

        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            assertTrue(wb.getNumberOfSheets() >= 3, "sheet count");
            Sheet detail = wb.getSheet("投产明细（填写）");
            if (detail == null) {
                detail = findSheetContains(wb, "投产明细");
            }
            assertNotNull(detail, "missing detail sheet");
            assertNotNull(findSheetContains(wb, "良率"), "missing yield sheet");
            assertFalse(wb.isSheetHidden(wb.getSheetIndex(detail)), "detail must be visible");
            assertFalse(hasPivotParts(bytes), "PC export must not contain pivot tables");
        }

        PpExportMergeAssert.assertNoDegenerateMerges(bytes);
        PpExportMergeAssert.assertPcExportHeadersAndData(bytes);
        assertFalse(detailXml.contains("spans=\""), "detail row spans must not clip cells");
        assertFalse(yieldXml.contains("spans=\""), "yield row spans must not clip cells");
        assertFalse(detailXml.contains("<ignoredErrors"), "stale ignoredErrors");
        assertFalse(yieldXml.contains("<ignoredErrors"), "stale ignoredErrors");

        System.out.println("=== PP PC export live ===");
        System.out.println("uploadUser=" + uploadUser);
        System.out.println("versionNo=" + versionNo);
        System.out.println("restrictPc(viewer mc)=" + pc);
        System.out.println("bytes=" + bytes.length);
        System.out.println("totalMs=" + ms);
        System.out.println("out=" + out.toAbsolutePath());

        assertTrue(ms < 240_000, "PC export too slow: " + ms + "ms");
    }

    private static boolean vmlHasSubmit(byte[] xlsx) throws Exception {
        java.util.Map<String, byte[]> zip = readZip(xlsx);
        String part = com.pva.service.PvaInventoryXlsmExporter.resolveWorksheetPartPath(zip, "投产明细");
        String base = part.substring(part.lastIndexOf('/') + 1);
        byte[] rels = zip.get("xl/worksheets/_rels/" + base + ".rels");
        if (rels == null) {
            return false;
        }
        String relXml = new String(rels, java.nio.charset.StandardCharsets.UTF_8);
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("Target=\"([^\"]+\\.vml)\"").matcher(relXml);
        while (matcher.find()) {
            String target = matcher.group(1).replace('\\', '/');
            String file = target.substring(target.lastIndexOf('/') + 1);
            byte[] vml = zip.get("xl/drawings/" + file);
            if (vml != null && new String(vml, java.nio.charset.StandardCharsets.UTF_8).contains("PvaSubmitProdDemand")) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasPivotParts(byte[] xlsx) throws Exception {
        try (java.util.zip.ZipInputStream zis = new java.util.zip.ZipInputStream(new ByteArrayInputStream(xlsx))) {
            java.util.zip.ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                String n = e.getName();
                if (n.startsWith("xl/pivotTables/") || n.startsWith("xl/pivotCache/")
                        || n.contains("pivotCacheDefinition")) {
                    return true;
                }
            }
        }
        return false;
    }

    private static java.util.Map<String, byte[]> readZip(byte[] xlsx) throws Exception {
        java.util.Map<String, byte[]> zip = new java.util.LinkedHashMap<>();
        try (java.util.zip.ZipInputStream zis = new java.util.zip.ZipInputStream(new ByteArrayInputStream(xlsx))) {
            java.util.zip.ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                zip.put(e.getName(), zis.readAllBytes());
            }
        }
        return zip;
    }

    private static String worksheetXml(byte[] xlsx, String namePart) throws Exception {
        java.util.Map<String, byte[]> zip = new java.util.LinkedHashMap<>();
        try (java.util.zip.ZipInputStream zis = new java.util.zip.ZipInputStream(new ByteArrayInputStream(xlsx))) {
            java.util.zip.ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                zip.put(e.getName(), zis.readAllBytes());
            }
        }
        String wbXml = new String(zip.get("xl/workbook.xml"), java.nio.charset.StandardCharsets.UTF_8);
        String rels = new String(zip.get("xl/_rels/workbook.xml.rels"), java.nio.charset.StandardCharsets.UTF_8);
        String part = com.pva.service.PvaInventoryXlsmExporter.resolveWorksheetPartPath(zip, namePart);
        byte[] xml = zip.get(part);
        if (xml == null) {
            throw new AssertionError("missing " + part + " workbook=" + wbXml + " rels=" + rels);
        }
        return new String(xml, java.nio.charset.StandardCharsets.UTF_8);
    }

    private static Sheet findSheetContains(Workbook wb, String part) {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            String name = wb.getSheetName(i);
            if (name != null && name.contains(part)) {
                return wb.getSheetAt(i);
            }
        }
        return null;
    }

    private Map<String, Object> resolvePcCase() {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT TOP 1 UploadUser, VersionNo, PC FROM dbo.PP_ProdDetail "
                        + "WHERE PC IS NOT NULL AND LTRIM(RTRIM(PC)) <> N'' "
                        + "ORDER BY UploadTime DESC, VersionNo DESC");
        return rows.isEmpty() ? null : rows.get(0);
    }
}
