package com.pva.service;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.apache.poi.openxml4j.util.ZipSecureFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipEntry;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 个人视图必须与 Excel 一样关闭默认网格线（showGridLines=0），否则 ONLYOFFICE 表外一片灰线。
 */
class ArrivalPlanProcurementGridLinesTest {

    @BeforeAll
    static void relaxZip() {
        ZipSecureFile.setMinInflateRatio(0.001);
    }

  @Test
    void personalViewFromSummaryPackageHasGridLinesOff() throws Exception {
        Path master = Paths.get("data/arrival-plan-archive/3a6e1f7e3cc8402c8f7bd5f850256d9b.xlsx");
        if (!Files.isRegularFile(master)) {
            return;
        }
        byte[] raw = Files.readAllBytes(master);
        ArrivalPlanArchiveFilter.Scan scan = ArrivalPlanArchiveFilter.scan(raw);
        String summary = ArrivalPlanArchiveFilter.pickSummarySheet(
                new java.util.ArrayList<>(scan.ownerColBySheet.keySet()));
        assertNotNull(summary);

        ArrivalPlanFastViewService fv = new ArrivalPlanFastViewService();
        ArrivalPlanEditorPrepService prep = new ArrivalPlanEditorPrepService();
        java.lang.reflect.Field inj = ArrivalPlanEditorPrepService.class
                .getDeclaredField("fastViewService");
        inj.setAccessible(true);
        inj.set(prep, fv);
        byte[] pkg = prep.buildSummaryOnlyPackage(raw, summary);
        String xml = firstWorksheetXml(pkg);
        assertTrue(xml.contains("showGridLines=\"0\""),
                "summary package must keep showGridLines=0");

        byte[] personal = fv.filterRowsFromSummaryPackage(pkg, scan, "战思宇", summary).data;
        xml = firstWorksheetXml(personal);
        assertTrue(xml.contains("showGridLines=\"0\""),
                "personal view must have showGridLines=0");
    }

    private static String firstWorksheetXml(byte[] xlsx) throws Exception {
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(xlsx))) {
            ZipEntry e;
            while ((e = zin.getNextEntry()) != null) {
                if (e.getName().startsWith("xl/worksheets/sheet") && e.getName().endsWith(".xml")) {
                    byte[] buf = zin.readAllBytes();
                    return new String(buf, StandardCharsets.UTF_8);
                }
            }
        }
        return "";
    }
}