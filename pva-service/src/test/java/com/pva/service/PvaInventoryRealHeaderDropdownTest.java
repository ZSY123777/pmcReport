package com.pva.service;

import com.pva.excel.PvaOriginalLayout;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 用**真实导出表头**（PvaOriginalLayout + 排除列）验证 4 个黄列都有下拉。
 *
 * <p>之前的用例只映射了 2 个字段，容易掩盖「表头对不上导致列映射缺失」的问题。</p>
 */
class PvaInventoryRealHeaderDropdownTest {

    /** 与 PvaInventoryXlsmExporter.SUBMIT_LABEL_TO_FIELD 一致 */
    private static final String[][] LABEL_TO_FIELD = {
            {"工厂", "Plant"},
            {"物料号", "MaterialNo"},
            {"仓库", "StorageLocation"},
            {"项目", "ProjectName"},
            {"物料归属", "MaterialBelong"},
            {"处理建议", "Advice"},
            {"公用/专用", "SharedType"},
            {"备注", "Remark"},
            {"消耗规则", "ConsumeRule"},
            {"消耗原因备注", "ConsumeRemark"}
    };

    @Test
    void allFourYellowColumnsGetDropdownsWithRealHeaders() throws Exception {
        List<String> headers = realExportHeaders();
        // 确认真实表头里确实有这 4 列
        for (String need : new String[]{"物料归属", "处理建议", "公用/专用", "消耗规则"}) {
            assertTrue(headers.contains(need), "真实表头缺少「" + need + "」；表头=" + headers);
        }

        Map<String, Integer> fieldToCol = new LinkedHashMap<String, Integer>();
        for (int i = 0; i < headers.size(); i++) {
            for (String[] pair : LABEL_TO_FIELD) {
                if (pair[0].equals(headers.get(i))) {
                    fieldToCol.put(pair[1], Integer.valueOf(i + 1));
                }
            }
        }
        assertTrue(fieldToCol.containsKey("MaterialBelong"), "列映射缺 MaterialBelong");
        assertTrue(fieldToCol.containsKey("Advice"), "列映射缺 Advice");
        assertTrue(fieldToCol.containsKey("SharedType"), "列映射缺 SharedType");
        assertTrue(fieldToCol.containsKey("ConsumeRule"), "列映射缺 ConsumeRule");

        byte[] data = buildWorkbook("PVA_Inventory", headers, fieldToCol);
        byte[] out = PvaInventoryXlsmExporter.finishSubmitWorkbookFromTemplate(
                data, loadTemplate(), "PVA_Inventory", fieldToCol, 4);
        String sheet1 = readZipEntry(out, "xl/worksheets/sheet1.xml");

        int dvCount = countOccurrences(sheet1, "<dataValidation ");
        assertTrue(dvCount >= 4, "黄列下拉数应 >=4，实际=" + dvCount + "；xml=" + snippet(sheet1));

        assertDropdown(sheet1, colLetter(fieldToCol.get("MaterialBelong")), "BOM内");
        assertDropdown(sheet1, colLetter(fieldToCol.get("Advice")), "继续使用");
        assertDropdown(sheet1, colLetter(fieldToCol.get("SharedType")), "专用");
        assertDropdown(sheet1, colLetter(fieldToCol.get("ConsumeRule")), "正常消耗");
    }

    private static List<String> realExportHeaders() {
        Set<String> exclude = PvaInventoryEditService.inventoryEditExportExcludedHeaders();
        Set<String> used = new HashSet<String>();
        List<String> headers = new ArrayList<String>();
        for (PvaOriginalLayout.Col col : PvaOriginalLayout.columns("inventory")) {
            String h = col.header;
            if (exclude.contains(h)) {
                continue;
            }
            if (used.add(h)) {
                headers.add(h);
            } else {
                int i = 2;
                while (!used.add(h + i)) {
                    i++;
                }
                headers.add(h + i);
            }
        }
        return headers;
    }

    private static String colLetter(Integer col1) {
        return org.apache.poi.ss.util.CellReference.convertNumToColString(col1.intValue() - 1);
    }

    private static void assertDropdown(String sheetXml, String col, String expectOption) {
        assertTrue(sheetXml.contains("sqref=\"" + col + "4:" + col),
                "列 " + col + " 缺少下拉；xml=" + snippet(sheetXml));
        assertTrue(sheetXml.contains(expectOption), "列 " + col + " 下拉缺少选项 " + expectOption);
    }

    private static String snippet(String xml) {
        int i = xml.indexOf("<dataValidations");
        return i < 0 ? "(无 dataValidations)" : xml.substring(i, Math.min(i + 800, xml.length()));
    }

    private static byte[] buildWorkbook(String sheetName, List<String> headers,
                                        Map<String, Integer> fieldToCol) throws Exception {
        XSSFWorkbook wb = new XSSFWorkbook();
        Sheet sheet = wb.createSheet(sheetName);
        Row dbRow = sheet.createRow(1);
        Row header = sheet.createRow(2);
        for (int i = 0; i < headers.size(); i++) {
            header.createCell(i).setCellValue(headers.get(i));
        }
        for (Map.Entry<String, Integer> e : fieldToCol.entrySet()) {
            dbRow.createCell(e.getValue().intValue() - 1).setCellValue(e.getKey());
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

    private static byte[] loadTemplate() throws Exception {
        try (InputStream in = PvaInventoryXlsmExporter.class
                .getResourceAsStream("/templates/PVA_InventorySubmit.zip")) {
            assertNotNull(in);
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
