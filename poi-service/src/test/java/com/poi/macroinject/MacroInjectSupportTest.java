package com.poi.macroinject;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MacroInjectSupportTest {

    private static final byte[] FAKE_BIN = "FAKE-VBA-BIN".getBytes(StandardCharsets.UTF_8);

    @Test
    void injectRealValueExportPack() throws Exception {
        MacroInjectPack pack = MacroInjectCatalog.requirePack("valueExport");
        byte[] expectedBin = MacroInjectCatalog.readResource(pack.getBinResource(), "missing bin");
        byte[] out = MacroInjectSupport.inject(buildXlsx(), pack);
        Map<String, byte[]> zip = readZip(out);
        assertArrayEquals(expectedBin, zip.get("xl/vbaProject.bin"));
        String ui = text(zip.get("customUI/customUI14.xml"));
        assertTrue(ui.contains("导出数值版"));
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(out))) {
            assertEquals("表1", wb.getSheetAt(0).getSheetName());
        }
    }

    @Test
    void injectForDownloadStampsPackRevisionAndApiBase() throws Exception {
        MacroInjectPack pack = MacroInjectCatalog.requirePack("valueExport");
        String rev = MacroInjectCatalog.revisionOf(pack);
        byte[] out = MacroInjectSupport.injectForDownload(
                buildXlsx(), pack, "http://127.0.0.1:8081/poi-api");
        String xml = text(readZip(out).get("xl/workbook.xml"));
        assertTrue(xml.contains("name=\"MiMacroPack\""));
        assertTrue(xml.contains("valueExport"));
        assertTrue(xml.contains("name=\"MiMacroRev\""));
        assertTrue(xml.contains("name=\"MiRev_valueExport\""));
        assertTrue(xml.contains(rev));
        assertTrue(xml.contains("name=\"MiApiBase\""));
        assertTrue(xml.contains("http://127.0.0.1:8081/poi-api"));
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(out))) {
            assertEquals("表1", wb.getSheetAt(0).getSheetName());
        }
    }

    @Test
    void injectAddsVbaAndValueExportRibbon() throws Exception {
        MacroInjectPack pack = MacroInjectCatalog.requirePack("valueExport");
        byte[] customUi = MacroInjectCatalog.readResource(pack.getCustomUiResource(), "missing ui");
        byte[] out = MacroInjectSupport.inject(buildXlsx(), FAKE_BIN, customUi, pack.getCustomUiTabId());
        Map<String, byte[]> zip = readZip(out);

        assertArrayEquals(FAKE_BIN, zip.get("xl/vbaProject.bin"));

        String contentTypes = text(zip.get("[Content_Types].xml"));
        assertTrue(contentTypes.contains("macroEnabled.main+xml"));
        assertTrue(contentTypes.contains("vbaProject.bin"));
        assertTrue(contentTypes.contains("customUI14.xml"));

        String ui = text(zip.get("customUI/customUI14.xml"));
        assertTrue(ui.contains("MpsRunValueExport"));
        assertTrue(ui.contains("导出数值版"));

        String workbookRels = text(zip.get("xl/_rels/workbook.xml.rels"));
        assertTrue(workbookRels.contains("vbaProject"));

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(out))) {
            assertEquals("表1", wb.getSheetAt(0).getSheetName());
            assertEquals("甲", wb.getSheetAt(0).getRow(0).getCell(0).getStringCellValue());
        }
    }

    @Test
    void existingRibbonKeepsOldTabAndAddsOurs() throws Exception {
        String oldUi = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                + "<customUI xmlns=\"http://schemas.microsoft.com/office/2009/07/customui\">"
                + "<ribbon><tabs>"
                + "<tab id=\"tabMpsExec\" label=\"产销宏\"><group id=\"g1\" label=\"执行\">"
                + "<button id=\"b1\" label=\"按映射排序\" onAction=\"MpsRunSort\"/>"
                + "</group></tab></tabs></ribbon></customUI>";
        MacroInjectPack pack = MacroInjectCatalog.requirePack("valueExport");
        byte[] customUi = MacroInjectCatalog.readResource(pack.getCustomUiResource(), "missing ui");
        byte[] out = MacroInjectSupport.inject(buildXlsx(oldUi), FAKE_BIN, customUi, pack.getCustomUiTabId());
        String merged = text(readZip(out).get("customUI/customUI14.xml"));
        assertTrue(merged.contains("tabMpsExec"));
        assertTrue(merged.contains("MpsRunSort"));
        assertTrue(merged.contains("tabMpsValueExport"));
        assertTrue(merged.contains("MpsRunValueExport"));
        assertEquals(1, countOccurrences(merged, "</tabs>"));
    }

    @Test
    void rejectsNonWorkbookBytes() {
        assertThrows(IllegalArgumentException.class,
                () -> MacroInjectSupport.inject("not-a-zip".getBytes(StandardCharsets.UTF_8),
                        FAKE_BIN, null, null));
    }

    @Test
    void unknownPackRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> MacroInjectCatalog.requirePack("not-a-pack"));
    }

    @Test
    void injectRealSuitePadPack() throws Exception {
        MacroInjectPack pack = MacroInjectCatalog.requirePack("suitePad");
        byte[] expectedBin = MacroInjectCatalog.readResource(pack.getBinResource(), "missing bin");
        byte[] out = MacroInjectSupport.injectForDownload(
                buildXlsx(), pack, "http://127.0.0.1:8081/poi-api");
        Map<String, byte[]> zip = readZip(out);
        assertArrayEquals(expectedBin, zip.get("xl/vbaProject.bin"));
        String ui = text(zip.get("customUI/customUI14.xml"));
        assertTrue(ui.contains("填供应商(提出人：王艳)"));
        assertTrue(ui.contains("MiRunSuitePad"));
        String xml = text(zip.get("xl/workbook.xml"));
        assertTrue(xml.contains("name=\"MiRev_suitePad\""));
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(out))) {
            assertEquals("表1", wb.getSheetAt(0).getSheetName());
        }
    }

    @Test
    void stampReusesEmptySelfClosingDefinedNames() throws Exception {
        byte[] base = buildXlsx();
        Map<String, byte[]> zip = readZip(base);
        String xml = text(zip.get("xl/workbook.xml"));
        if (!xml.contains("<definedNames")) {
            xml = xml.replace("</workbook>", "<definedNames/></workbook>");
            zip.put("xl/workbook.xml", xml.getBytes(StandardCharsets.UTF_8));
            base = writeZip(zip);
        }
        MacroInjectPack pack = MacroInjectCatalog.requirePack("suitePad");
        byte[] out = MacroInjectSupport.injectForDownload(
                base, pack, "http://127.0.0.1:8081/poi-api");
        String stamped = text(readZip(out).get("xl/workbook.xml"));
        assertEquals(1, countOccurrences(stamped, "<definedNames"));
        assertEquals(1, countOccurrences(stamped, "</definedNames>"));
        assertTrue(stamped.contains("name=\"MiRev_suitePad\""));
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(out))) {
            assertEquals("表1", wb.getSheetAt(0).getSheetName());
        }
    }

    @Test
    void suitePadInjectKeepsValueExportMacros() throws Exception {
        MacroInjectPack valuePack = MacroInjectCatalog.requirePack("valueExport");
        byte[] withValue = MacroInjectSupport.injectForDownload(
                buildXlsx(), valuePack, "http://127.0.0.1:8081/poi-api");
        MacroInjectPack suitePack = MacroInjectCatalog.requirePack("suitePad");
        byte[] both = MacroInjectSupport.injectForDownload(
                withValue, suitePack, "http://127.0.0.1:8081/poi-api");
        VbaProject project = VbaProject.read(readZip(both).get("xl/vbaProject.bin"));
        assertTrue(project.moduleNames().contains("MpsMacroValueExport"));
        assertTrue(project.moduleNames().contains("MiSuitePad"));
        assertTrue(project.sourceOf(project.find("MpsMacroValueExport")).contains("导出数值版"));
        String ui = text(readZip(both).get("customUI/customUI14.xml"));
        assertTrue(ui.contains("导出数值版"));
        assertTrue(ui.contains("填供应商(提出人：王艳)"));
        String xml = text(readZip(both).get("xl/workbook.xml"));
        assertTrue(xml.contains("name=\"MiRev_valueExport\""));
        assertTrue(xml.contains("name=\"MiRev_suitePad\""));
    }

    @Test
    void downloadInjectKeepsExistingMacrosAndReplacesSameModule() throws Exception {
        byte[] host = MacroInjectSupport.inject(
                buildXlsx(),
                readResource("/modelprodsales/vbaProject-refresh.bin"),
                null,
                null);
        MacroInjectPack pack = MacroInjectCatalog.requirePack("valueExport");
        byte[] once = MacroInjectSupport.injectForDownload(host, pack, "http://127.0.0.1:8081/poi-api");
        VbaProject first = VbaProject.read(readZip(once).get("xl/vbaProject.bin"));
        assertTrue(first.moduleNames().contains("MpsRefresh"));
        assertTrue(first.moduleNames().contains("MpsMacroValueExport"));
        assertTrue(first.sourceOf(first.find("MpsRefresh")).contains("MpsRunGenerateProd"));

        byte[] twice = MacroInjectSupport.injectForDownload(once, pack, "http://127.0.0.1:8081/poi-api");
        VbaProject second = VbaProject.read(readZip(twice).get("xl/vbaProject.bin"));
        assertTrue(second.moduleNames().contains("MpsRefresh"));
        assertEquals(1, countNames(second.moduleNames(), "MpsMacroValueExport"));
        String xml = text(readZip(twice).get("xl/workbook.xml"));
        assertTrue(xml.contains("name=\"MiRev_valueExport\""));
    }

    @Test
    void outputNameKeepsBaseAsXlsm() {
        assertEquals("报表.xlsm", MacroInjectSupport.xlsmName("报表.xlsx"));
        assertEquals("报表.xlsm", MacroInjectSupport.xlsmName("C:\\tmp\\报表.xlsm"));
        assertEquals("宏注入.xlsm", MacroInjectSupport.xlsmName(null));
    }

    private static byte[] readResource(String path) throws Exception {
        try (java.io.InputStream in = MacroInjectSupportTest.class.getResourceAsStream(path)) {
            if (in == null) {
                throw new IllegalStateException("missing " + path);
            }
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) >= 0) {
                if (n > 0) {
                    bos.write(buf, 0, n);
                }
            }
            return bos.toByteArray();
        }
    }

    private static int countNames(java.util.List<String> names, String want) {
        int count = 0;
        for (String name : names) {
            if (want.equals(name)) {
                count++;
            }
        }
        return count;
    }

    private static byte[] buildXlsx() throws Exception {
        return buildXlsx(null);
    }

    private static byte[] buildXlsx(String existingCustomUi) throws Exception {
        byte[] base;
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Row row = wb.createSheet("表1").createRow(0);
            row.createCell(0).setCellValue("甲");
            row.createCell(1).setCellValue(42);
            try (ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
                wb.write(bos);
                base = bos.toByteArray();
            }
        }
        if (existingCustomUi == null) {
            return base;
        }
        Map<String, byte[]> zip = readZip(base);
        zip.put("customUI/customUI14.xml", existingCustomUi.getBytes(StandardCharsets.UTF_8));
        try (ByteArrayOutputStream bos = new ByteArrayOutputStream();
             java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(bos)) {
            for (Map.Entry<String, byte[]> entry : zip.entrySet()) {
                zos.putNextEntry(new ZipEntry(entry.getKey()));
                zos.write(entry.getValue());
                zos.closeEntry();
            }
            zos.finish();
            return bos.toByteArray();
        }
    }

    private static byte[] writeZip(Map<String, byte[]> zip) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        java.util.zip.ZipOutputStream zos = new java.util.zip.ZipOutputStream(bos);
        try {
            for (Map.Entry<String, byte[]> entry : zip.entrySet()) {
                zos.putNextEntry(new ZipEntry(entry.getKey()));
                zos.write(entry.getValue());
                zos.closeEntry();
            }
            zos.finish();
        } finally {
            zos.close();
        }
        return bos.toByteArray();
    }

    private static Map<String, byte[]> readZip(byte[] bytes) throws Exception {
        Map<String, byte[]> map = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (entry.isDirectory()) {
                    continue;
                }
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = zis.read(buf)) >= 0) {
                    if (n > 0) {
                        bos.write(buf, 0, n);
                    }
                }
                map.put(entry.getName(), bos.toByteArray());
            }
        }
        return map;
    }

    private static String text(byte[] bytes) {
        return new String(bytes, StandardCharsets.UTF_8);
    }

    private static int countOccurrences(String text, String needle) {
        int count = 0;
        int at = 0;
        while ((at = text.indexOf(needle, at)) >= 0) {
            count++;
            at += needle.length();
        }
        return count;
    }
}
