package com.pva.service;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 页面用下拉选字段，导出的 Excel 也必须是下拉（数据验证），不能只让用户手打。
 */
class PvaInventoryXlsmDropdownTest {

    private static final String[] INVENTORY_HEADERS = {
            "工厂", "物料号", "物料描述", "仓库", "数量", "价值", "项目",
            "物料归属", "处理建议", "公用/专用", "备注", "消耗规则", "消耗原因备注"
    };

    @Test
    void inventoryExportHasDropdownsForAllSelectColumns() throws Exception {
        byte[] template = loadTemplate("/templates/PVA_InventorySubmit.zip");
        Map<String, Integer> fieldToCol = new LinkedHashMap<String, Integer>();
        fieldToCol.put("MaterialBelong", 8);
        fieldToCol.put("Advice", 9);
        fieldToCol.put("SharedType", 10);
        fieldToCol.put("ConsumeRule", 12);

        byte[] out = buildExport(template, "xl/worksheets/sheet1.xml", fieldToCol);
        String sheet1 = readZipEntry(out, "xl/worksheets/sheet1.xml");

        assertDropdown(sheet1, "H", "BOM内", "组件", "成品", "BOM外", "EVB");
        assertDropdown(sheet1, "I", "继续使用", "待报废", "待核实", "二供验证", "待处理", "ECN报废", "已转/已用");
        assertDropdown(sheet1, "J", "专用", "公用", "二供", "辅耗材");
        assertDropdown(sheet1, "L", "正常消耗", "缓慢消耗", "无法消耗");
        assertEquals(4, countOccurrences(sheet1, "<dataValidation "), sheet1);
    }

    @Test
    void opoExportHasDropdownForCancelFlag() throws Exception {
        byte[] template = loadTemplate("/templates/PVA_OpoSubmit.zip");
        Map<String, Integer> fieldToCol = new LinkedHashMap<String, Integer>();
        fieldToCol.put("CancelFlag", 6);

        byte[] dataBytes = buildDataWorkbook(
                "PVA_Opo",
                new String[]{"公司代码", "采购订单", "行项目号", "物料号", "项目", "是否取消 (MC选序列)", "备注", "采购回复"},
                fieldToCol);
        byte[] out = PvaInventoryXlsmExporter.finishSubmitWorkbookFromTemplate(
                dataBytes, template, "PVA_Opo", fieldToCol, 6);

        String sheet1 = readZipEntry(out, "xl/worksheets/sheet1.xml");
        assertDropdown(sheet1, "F", "无法取消", "否", "Hold", "取消尾单");
        assertEquals(1, countOccurrences(sheet1, "<dataValidation "), sheet1);
    }

    /** 只有「消耗规则」的映射时不应凭空给其它列写下拉（避免表头错位时误伤非黄列）。 */
    @Test
    void onlyMappedColumnsGetDropdowns() throws Exception {
        byte[] template = loadTemplate("/templates/PVA_InventorySubmit.zip");
        Map<String, Integer> fieldToCol = new LinkedHashMap<String, Integer>();
        fieldToCol.put("ConsumeRule", 12);

        byte[] out = buildExport(template, "xl/worksheets/sheet1.xml", fieldToCol);
        String sheet1 = readZipEntry(out, "xl/worksheets/sheet1.xml");
        assertEquals(1, countOccurrences(sheet1, "<dataValidation "), sheet1);
        assertTrue(sheet1.contains("sqref=\"L4:"), sheet1);
    }

    /** Excel 对 worksheet 子元素顺序敏感：dataValidations 必须在 autoFilter/mergeCells 之后。 */
    @Test
    void dataValidationsKeepSchemaOrder() throws Exception {
        byte[] template = loadTemplate("/templates/PVA_InventorySubmit.zip");
        Map<String, Integer> fieldToCol = new LinkedHashMap<String, Integer>();
        fieldToCol.put("MaterialBelong", 8);
        fieldToCol.put("ConsumeRule", 12);

        byte[] dataBytes = buildDataWorkbook("PVA_Inventory", INVENTORY_HEADERS, fieldToCol);
        byte[] merged = PvaInventoryXlsmExporter.mergeIntoTemplate(template, dataBytes);
        // 模拟真实导出：已设置自动筛选 + 合并单元格
        byte[] withFilter = PvaInventoryXlsmExporter.replaceWorksheetXmlForTest(merged, "xl/worksheets/sheet1.xml",
                xml -> xml.replace("</sheetData>", "</sheetData>"
                        + "<mergeCells count=\"1\"><mergeCell ref=\"A1:B1\"/></mergeCells>"
                        + "<autoFilter ref=\"A3:M6\"/>"));
        byte[] out = PvaInventoryXlsmExporter.patchListValidationsInZip(
                PvaInventoryXlsmExporter.sanitizeXlsmPackage(withFilter), "PVA_Inventory", 4, fieldToCol, 6);
        String sheet1 = readZipEntry(out, "xl/worksheets/sheet1.xml");

        int mergeIdx = sheet1.indexOf("<mergeCells");
        int filterIdx = sheet1.indexOf("<autoFilter");
        int dvIdx = sheet1.indexOf("<dataValidations");
        int marginsIdx = sheet1.indexOf("<pageMargins");
        int legacyIdx = sheet1.indexOf("<legacyDrawing");
        assertTrue(mergeIdx > 0 && filterIdx > mergeIdx && dvIdx > filterIdx && marginsIdx > dvIdx
                && legacyIdx > marginsIdx, "bad element order: " + sheet1);
        assertEquals(2, countOccurrences(sheet1, "<dataValidation "), sheet1);
    }

    private static byte[] buildExport(byte[] template, String unused, Map<String, Integer> fieldToCol)
            throws Exception {
        byte[] dataBytes = buildDataWorkbook("PVA_Inventory", INVENTORY_HEADERS, fieldToCol);
        return PvaInventoryXlsmExporter.finishSubmitWorkbookFromTemplate(
                dataBytes, template, "PVA_Inventory", fieldToCol, 6);
    }

    private static byte[] buildDataWorkbook(String sheetName, String[] headers, Map<String, Integer> fieldToCol)
            throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        Sheet sheet = wb.createSheet(sheetName);
        Row dbRow = sheet.createRow(1);
        Row header = sheet.createRow(2);
        for (int i = 0; i < headers.length; i++) {
            header.createCell(i).setCellValue(headers[i]);
            String field = fieldForHeader(headers[i]);
            if (field != null) {
                dbRow.createCell(i).setCellValue(field);
            }
        }
        for (int r = 3; r <= 5; r++) {
            Row row = sheet.createRow(r);
            row.createCell(0).setCellValue("SZ");
            row.createCell(1).setCellValue("MAT-" + r);
        }
        wb.createSheet("_PVA");
        wb.createSheet("项目清单");
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        wb.write(buf);
        wb.close();
        return buf.toByteArray();
    }

    private static String fieldForHeader(String header) {
        if ("物料归属".equals(header)) {
            return "MaterialBelong";
        }
        if ("处理建议".equals(header)) {
            return "Advice";
        }
        if ("公用/专用".equals(header)) {
            return "SharedType";
        }
        if ("消耗规则".equals(header)) {
            return "ConsumeRule";
        }
        if ("是否取消 (MC选序列)".equals(header)) {
            return "CancelFlag";
        }
        return null;
    }

    private static void assertDropdown(String sheetXml, String col, String... options) {
        assertTrue(sheetXml.contains("sqref=\"" + col + "4:" + col), "missing dropdown on column " + col
                + "; sheet=" + sheetXml);
        for (String option : options) {
            assertTrue(sheetXml.contains(option), "dropdown on " + col + " missing option " + option);
        }
    }

    private static byte[] loadTemplate(String path) throws Exception {
        try (InputStream in = PvaInventoryXlsmExporter.class.getResourceAsStream(path)) {
            assertNotNull(in, "missing template resource " + path);
            return in.readAllBytes();
        }
    }

    private static String readZipEntry(byte[] bytes, String name) throws Exception {
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(bytes))) {
            java.util.zip.ZipEntry entry;
            while ((entry = zis.getNextEntry()) != null) {
                if (name.equals(entry.getName())) {
                    return new String(zis.readAllBytes(), StandardCharsets.UTF_8);
                }
            }
        }
        throw new AssertionError("missing zip entry: " + name);
    }

    private static int countOccurrences(String text, String needle) {
        int count = 0;
        int idx = 0;
        while ((idx = text.indexOf(needle, idx)) >= 0) {
            count++;
            idx += needle.length();
        }
        return count;
    }
}
