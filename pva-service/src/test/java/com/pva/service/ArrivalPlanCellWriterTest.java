package com.pva.service;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 保存功能：只改单元格的值，样式必须原样保留。
 */
class ArrivalPlanCellWriterTest {

    /** 造一个带边框 + 底色的表，表头在第 0 行，C 列是采购。 */
    private static byte[] sample() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("测试表");
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("项目");
            header.createCell(1).setCellValue("类型");
            header.createCell(2).setCellValue("采购");
            header.createCell(3).setCellValue("备注");

            for (int i = 0; i < 3; i++) {
                Row row = sheet.createRow(i + 1);
                row.createCell(0).setCellValue("P" + i);
                row.createCell(1).setCellValue("到料计划");
                row.createCell(2).setCellValue(i == 1 ? "李四" : "张三");
                row.createCell(3).setCellValue("原备注" + i);
            }
            // 给第 1 行第 3 列加边框 + 黄色底
            CellStyle styled = wb.createCellStyle();
            styled.setBorderTop(org.apache.poi.ss.usermodel.BorderStyle.THIN);
            styled.setBorderBottom(org.apache.poi.ss.usermodel.BorderStyle.THIN);
            styled.setBorderLeft(org.apache.poi.ss.usermodel.BorderStyle.THIN);
            styled.setBorderRight(org.apache.poi.ss.usermodel.BorderStyle.THIN);
            styled.setFillForegroundColor(org.apache.poi.ss.usermodel.IndexedColors.YELLOW.getIndex());
            styled.setFillPattern(org.apache.poi.ss.usermodel.FillPatternType.SOLID_FOREGROUND);
            sheet.getRow(1).getCell(3).setCellStyle(styled);

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            return out.toByteArray();
        }
    }

    @Test
    void save_changesValueButKeepsStyle() throws Exception {
        byte[] src = sample();
        List<ArrivalPlanCellWriter.Edit> edits = new ArrayList<ArrivalPlanCellWriter.Edit>();
        ArrivalPlanCellWriter.Edit e = new ArrivalPlanCellWriter.Edit();
        e.row = 1;      // 第 2 行（张三）
        e.col = 3;      // 备注列
        e.value = "改后的备注";
        edits.add(e);

        ArrivalPlanCellWriter.SaveResult r =
                new ArrivalPlanCellWriter().apply(src, "测试表", edits, null, null);
        assertEquals(1, r.written, "应写入 1 格");
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.bytes))) {
            Sheet sheet = wb.getSheet("测试表");
            Cell cell = sheet.getRow(1).getCell(3);
            assertEquals("改后的备注", cell.getStringCellValue(), "值应已更新");
            CellStyle cs = cell.getCellStyle();
            assertEquals(org.apache.poi.ss.usermodel.BorderStyle.THIN, cs.getBorderTop(),
                    "边框必须保留");
            assertEquals(org.apache.poi.ss.usermodel.IndexedColors.YELLOW.getIndex(),
                    cs.getFillForegroundColor(), "底色必须保留");
        }
    }

    @Test
    void save_rejectsOtherOwnersRow() throws Exception {
        byte[] src = sample();
        List<ArrivalPlanCellWriter.Edit> edits = new ArrayList<ArrivalPlanCellWriter.Edit>();
        ArrivalPlanCellWriter.Edit e = new ArrivalPlanCellWriter.Edit();
        e.row = 2;   // 第 3 行是「李四」
        e.col = 3;
        e.value = "张三想改李四的";
        edits.add(e);

        // 以「张三」身份保存，应被拒绝
        ArrivalPlanCellWriter.SaveResult r =
                new ArrivalPlanCellWriter().apply(src, "测试表", edits, null, "张三");
        assertEquals(0, r.written, "不能改别人的行");
        assertTrue(!r.skipped.isEmpty(), "应给出跳过原因");
        System.out.println("SKIP-REASON " + r.skipped.get(0));
    }

    @Test
    void save_rejectsHeaderRow() throws Exception {
        byte[] src = sample();
        List<ArrivalPlanCellWriter.Edit> edits = new ArrayList<ArrivalPlanCellWriter.Edit>();
        ArrivalPlanCellWriter.Edit e = new ArrivalPlanCellWriter.Edit();
        e.row = 0;   // 表头
        e.col = 0;
        e.value = "改表头";
        edits.add(e);

        ArrivalPlanCellWriter.SaveResult r =
                new ArrivalPlanCellWriter().apply(src, "测试表", edits, null, null);
        assertEquals(0, r.written, "不能改表头");
    }

    @Test
    void save_usesRowMapForFilteredView() throws Exception {
        byte[] src = sample();
        // 模拟过滤视图：界面第 0 行 = 表头(原0)，界面第 1 行 = 原第 2 行（李四）
        List<Integer> rowMap = new ArrayList<Integer>();
        rowMap.add(0);
        rowMap.add(2);

        List<ArrivalPlanCellWriter.Edit> edits = new ArrayList<ArrivalPlanCellWriter.Edit>();
        ArrivalPlanCellWriter.Edit e = new ArrivalPlanCellWriter.Edit();
        e.row = 1;      // 界面第 2 行
        e.col = 3;
        e.value = "写到原第3行";
        edits.add(e);

        ArrivalPlanCellWriter.SaveResult r =
                new ArrivalPlanCellWriter().apply(src, "测试表", edits, rowMap, "李四");
        assertEquals(1, r.written, "应该成功");
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(r.bytes))) {
            // 原第 3 行（index 2）的值应被改
            assertEquals("写到原第3行",
                    wb.getSheet("测试表").getRow(2).getCell(3).getStringCellValue(),
                    "rowMap 应把界面行还原成原行");
            // 原第 2 行不能被误改
            assertNotEquals("写到原第3行",
                    wb.getSheet("测试表").getRow(1).getCell(3).getStringCellValue(),
                    "不能误改相邻行");
        }
    }
}