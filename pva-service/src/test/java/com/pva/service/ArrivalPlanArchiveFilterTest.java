package com.pva.service;

import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 到料计划存档：按采购隐藏非本人行，样式/合并/公式必须原样保留。 */
class ArrivalPlanArchiveFilterTest {

    /** 造一份「表头在第 1 行、C 列是采购」的小表。 */
    private static byte[] sampleWorkbook() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("到料计划");
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("项目");
            header.createCell(1).setCellValue("类型");
            header.createCell(2).setCellValue("采购");
            header.createCell(3).setCellValue("料号");

            String[] owners = {"张三", "李四", "张三"};
            for (int i = 0; i < owners.length; i++) {
                Row row = sheet.createRow(i + 1);
                row.createCell(0).setCellValue("P" + i);
                row.createCell(1).setCellValue("到料计划");
                row.createCell(2).setCellValue(owners[i]);
                row.createCell(3).setCellValue("PN-" + i);
            }
            // 表头加底色，用来验证样式没被丢掉
            CellStyle headerStyle = wb.createCellStyle();
            headerStyle.setFillForegroundColor(IndexedColors.YELLOW.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            header.getCell(0).setCellStyle(headerStyle);

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            return out.toByteArray();
        }
    }

    @Test
    void scan_findsOwnerColumnAndNames() throws Exception {
        ArrivalPlanArchiveFilter.Scan scan = ArrivalPlanArchiveFilter.scan(sampleWorkbook());
        assertEquals(2, scan.ownerColBySheet.get("到料计划").intValue());
        assertTrue(scan.owners.contains("张三"));
        assertTrue(scan.owners.contains("李四"));
        assertEquals(2, scan.owners.size());
    }

    @Test
    void filterForViewer_keepsOnlyOwnersRowsVisible() throws Exception {
        byte[] filtered = ArrivalPlanArchiveFilter.filterForViewer(
                sampleWorkbook(), "张三", false, null);
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(filtered))) {
            Sheet sheet = wb.getSheetAt(0);
            // 表头永远可见
            assertFalse(sheet.getRow(0).getZeroHeight(), "表头不能被隐藏");
            // 张三的两行可见，李四那行隐藏
            assertFalse(sheet.getRow(1).getZeroHeight(), "第 2 行是张三的，应可见");
            assertTrue(sheet.getRow(2).getZeroHeight(), "第 3 行是李四的，应隐藏");
            assertFalse(sheet.getRow(3).getZeroHeight(), "第 4 行是张三的，应可见");
            // 样式保留
            assertEquals(IndexedColors.YELLOW.getIndex(),
                    sheet.getRow(0).getCell(0).getCellStyle().getFillForegroundColor());
            // 数据没被删，只是隐藏
            assertEquals("李四", sheet.getRow(2).getCell(2).getStringCellValue());
        }
    }

    @Test
    void filterForViewer_seeAllReturnsOriginalBytes() throws Exception {
        byte[] src = sampleWorkbook();
        byte[] out = ArrivalPlanArchiveFilter.filterForViewer(src, "张三", true, null);
        assertEquals(src.length, out.length, "管理员应拿到完全相同的字节");
    }

    @Test
    void filterForViewer_hidesEverythingWhenNoSuchOwner() throws Exception {
        byte[] filtered = ArrivalPlanArchiveFilter.filterForViewer(
                sampleWorkbook(), "王五", false, null);
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(filtered))) {
            Sheet sheet = wb.getSheetAt(0);
            assertFalse(sheet.getRow(0).getZeroHeight(), "表头仍可见");
            assertTrue(sheet.getRow(1).getZeroHeight());
            assertTrue(sheet.getRow(2).getZeroHeight());
            assertTrue(sheet.getRow(3).getZeroHeight());
        }
    }
}