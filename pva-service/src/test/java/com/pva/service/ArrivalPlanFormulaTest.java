package com.pva.service;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 公式支持：
 * 1) 公式必须下发（f 字段）；
 * 2) 采购列写 =C9（沿用上一行）时，过滤要能识别出归属。
 */
class ArrivalPlanFormulaTest {

    /** 表头第 0 行；C 列（index 2）是采购；第 3、4 行用 =C2 沿用第 2 行的采购。 */
    private static byte[] wb() throws Exception {
        try (Workbook w = new XSSFWorkbook()) {
            Sheet s = w.createSheet("测试");
            Row h = s.createRow(0);
            h.createCell(0).setCellValue("项目");
            h.createCell(1).setCellValue("类型");
            h.createCell(2).setCellValue("采购");
            h.createCell(3).setCellValue("数量");

            Row r1 = s.createRow(1);
            r1.createCell(0).setCellValue("P1");
            r1.createCell(1).setCellValue("到料");
            r1.createCell(2).setCellValue("张三");
            r1.createCell(3).setCellValue(10);

            // 第 3 行：采购列 =C2（沿用第 2 行的张三）
            Row r2 = s.createRow(2);
            r2.createCell(0).setCellValue("P2");
            r2.createCell(1).setCellValue("到料");
            r2.createCell(2).setCellFormula("C2");
            r2.createCell(3).setCellValue(20);

            // 第 4 行：采购列 =C3（链式沿用）
            Row r3 = s.createRow(3);
            r3.createCell(0).setCellValue("P3");
            r3.createCell(1).setCellValue("到料");
            r3.createCell(2).setCellFormula("C3");
            r3.createCell(3).setCellValue(30);

            // 第 5 行：李四
            Row r4 = s.createRow(4);
            r4.createCell(0).setCellValue("P4");
            r4.createCell(1).setCellValue("到料");
            r4.createCell(2).setCellValue("李四");
            r4.createCell(3).setCellValue(40);

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            w.write(out);
            return out.toByteArray();
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void formulaIsSentToFrontend() throws Exception {
        Map<String, Object> sheet = ArrivalPlanSheetJsonBuilder.build(wb(), "测试", 0, null, true);
        List<Map<String, Object>> cells = (List<Map<String, Object>>) sheet.get("celldata");

        boolean foundFormula = false;
        for (Map<String, Object> c : cells) {
            if (((Number) c.get("r")).intValue() == 2 && ((Number) c.get("c")).intValue() == 2) {
                Map<String, Object> v = (Map<String, Object>) c.get("v");
                assertEquals("C2", v.get("f"), "公式应下发，且不带前导 =");
                foundFormula = true;
                break;
            }
        }
        assertTrue(foundFormula, "第 3 行 C 列应有公式");
        System.out.println("FORMULA_OK=true");
    }

    @Test
    @SuppressWarnings("unchecked")
    void ownerFormula_tracesUpAndKeepsRows() throws Exception {
        // 以张三身份过滤：第 2、3、4 行（index 1,2,3）都应保留
        byte[] data = wb();
        // 先清掉公式缓存，模拟「文件保存时没算过公式」的情况
        Map<String, Object> sheet = ArrivalPlanSheetJsonBuilder.build(data, "测试", 0, "张三", false);

        List<Map<String, Object>> cells = (List<Map<String, Object>>) sheet.get("celldata");
        java.util.Set<Integer> rows = new java.util.HashSet<Integer>();
        for (Map<String, Object> c : cells) {
            rows.add(((Number) c.get("r")).intValue());
        }
        // 表头(0) + 张三三行(1,2,3)；李四那行(4)不应出现
        assertTrue(rows.contains(0), "表头必须保留");
        assertTrue(rows.contains(1), "第 2 行是张三");
        assertTrue(rows.contains(2), "第 3 行 =C2 应被识别为张三");
        assertTrue(rows.contains(3), "第 4 行 =C3 链式应被识别为张三");
        assertTrue(!rows.contains(4), "第 5 行是李四，应被隐藏");
        System.out.println("ROWS=" + rows + " keptRows=" + sheet.get("keptRows"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void rowNumbersAreNative() throws Exception {
        Map<String, Object> sheet = ArrivalPlanSheetJsonBuilder.build(wb(), "测试", 0, "张三", false);
        // 行号必须与 Excel 一致：李四在第 5 行(index 4)，被隐藏后张三的行号不变
        List<Map<String, Object>> cells = (List<Map<String, Object>>) sheet.get("celldata");
        int maxRow = 0;
        for (Map<String, Object> c : cells) {
            maxRow = Math.max(maxRow, ((Number) c.get("r")).intValue());
        }
        assertEquals(3, maxRow, "最大行号应是 3（第 4 行），不是被压缩后的行数");
        assertEquals("native", sheet.get("rowMapMode"));
    }
}