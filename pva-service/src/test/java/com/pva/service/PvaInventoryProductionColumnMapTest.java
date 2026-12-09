package com.pva.service;

import com.pva.excel.PvaOriginalLayout;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 用生产代码真实的列映射（{@code writeHiddenDbNameRow}）+ 真实导出表头，
 * 验证 4 个黄列都会被识别并各自写上下拉。
 *
 * <p>这条用例的作用：如果只有 2 个下拉，说明列映射某几列没被识别，而不是下拉代码本身的问题。</p>
 */
class PvaInventoryProductionColumnMapTest {

    @Test
    void productionColumnMapFindsAllFourYellowColumns() throws Exception {
        List<String> headers = realExportHeaders();

        XSSFWorkbook wb = new XSSFWorkbook();
        try {
            Sheet sheet = wb.createSheet("PVA_Inventory");
            sheet.createRow(0);  // 按钮行
            sheet.createRow(1);  // 英文字段名行（由生产方法写入）
            Row header = sheet.createRow(2);
            for (int i = 0; i < headers.size(); i++) {
                header.createCell(i).setCellValue(headers.get(i));
            }

            PvaInventoryXlsmExporter exporter = new PvaInventoryXlsmExporter(null, null, "");
            Method m = PvaInventoryXlsmExporter.class.getDeclaredMethod(
                    "writeHiddenDbNameRow", org.apache.poi.ss.usermodel.Workbook.class, Sheet.class);
            m.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<String, Integer> fieldToCol = (Map<String, Integer>) m.invoke(exporter, wb, sheet);

            System.out.println("[production map] " + fieldToCol);

            assertTrue(fieldToCol.containsKey("MaterialBelong"),
                    "生产列映射缺 物料归属；实际=" + fieldToCol);
            assertTrue(fieldToCol.containsKey("Advice"),
                    "生产列映射缺 处理建议；实际=" + fieldToCol);
            assertTrue(fieldToCol.containsKey("SharedType"),
                    "生产列映射缺 公用/专用；实际=" + fieldToCol);
            assertTrue(fieldToCol.containsKey("ConsumeRule"),
                    "生产列映射缺 消耗规则；实际=" + fieldToCol);

            // 4 列位置必须和表头一致
            AssertCol(headers, fieldToCol, "物料归属", "MaterialBelong");
            AssertCol(headers, fieldToCol, "处理建议", "Advice");
            AssertCol(headers, fieldToCol, "公用/专用", "SharedType");
            AssertCol(headers, fieldToCol, "消耗规则", "ConsumeRule");
        } finally {
            wb.close();
        }
    }

    @Test
    void exportWithProductionMapWritesFourDropdowns() throws Exception {
        List<String> headers = realExportHeaders();
        XSSFWorkbook wb = new XSSFWorkbook();
        byte[] data;
        Map<String, Integer> fieldToCol = new LinkedHashMap<String, Integer>();
        try {
            Sheet sheet = wb.createSheet("PVA_Inventory");
            sheet.createRow(0);
            sheet.createRow(1);
            Row header = sheet.createRow(2);
            for (int i = 0; i < headers.size(); i++) {
                header.createCell(i).setCellValue(headers.get(i));
            }
            PvaInventoryXlsmExporter exporter = new PvaInventoryXlsmExporter(null, null, "");
            Method m = PvaInventoryXlsmExporter.class.getDeclaredMethod(
                    "writeHiddenDbNameRow", org.apache.poi.ss.usermodel.Workbook.class, Sheet.class);
            m.setAccessible(true);
            @SuppressWarnings("unchecked")
            Map<String, Integer> mapped = (Map<String, Integer>) m.invoke(exporter, wb, sheet);
            fieldToCol.putAll(mapped);

            for (int r = 3; r <= 5; r++) {
                Row row = sheet.createRow(r);
                row.createCell(0).setCellValue("SZ");
                row.createCell(1).setCellValue("MAT-" + r);
            }
            wb.createSheet("_PVA");
            wb.createSheet("项目清单");
            ByteArrayOutputStream buf = new ByteArrayOutputStream();
            wb.write(buf);
            data = buf.toByteArray();
        } finally {
            wb.close();
        }

        byte[] out = PvaInventoryXlsmExporter.finishSubmitWorkbookFromTemplate(
                data, loadTemplate(), "PVA_Inventory", fieldToCol, 5);
        String sheet1 = readZipEntry(out, "xl/worksheets/sheet1.xml");

        int dvCount = countOccurrences(sheet1, "<dataValidation ");
        int idx = sheet1.indexOf("<dataValidations");
        String block = idx < 0 ? "(无)" : sheet1.substring(idx, Math.min(idx + 1500, sheet1.length()));
        System.out.println("[dropdowns] count=" + dvCount + " colmap=" + fieldToCol);
        System.out.println("[dropdowns xml] " + block);

        java.nio.file.Files.write(java.nio.file.Path.of("target/real-export-dropdowns.xlsm"), out);
        System.out.println("[dropdowns] 已写出 target/real-export-dropdowns.xlsm");

        assertTrue(dvCount >= 4, "黄列下拉应 >=4 个，实际=" + dvCount + "；列映射=" + fieldToCol
                + "；xml=" + block);
    }

    private static void AssertCol(List<String> headers, Map<String, Integer> map,
                                  String label, String field) {
        int expect = headers.indexOf(label) + 1;
        assertEquals(expect, map.get(field).intValue(),
                label + " 列号应为 " + expect + "，实际=" + map.get(field));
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
