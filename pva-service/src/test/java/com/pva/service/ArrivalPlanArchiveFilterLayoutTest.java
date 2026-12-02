package com.pva.service;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 版式不固定：表头在第 8 行、采购列不在 C 列、采购跨行合并，都要能正确分发。 */
class ArrivalPlanArchiveFilterLayoutTest {

    /** 第 8 行才是表头；采购列在第 5 列（F）；采购名跨 3 行合并。 */
    private static byte[] irregularWorkbook() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("RD瓶颈（汇总)");
            // 前 7 行是标题区
            sheet.createRow(0).createCell(0).setCellValue("TOP7 瓶颈明细汇总");
            for (int r = 1; r < 7; r++) {
                sheet.createRow(r);
            }
            Row header = sheet.createRow(7);
            header.createCell(0).setCellValue("项目");
            header.createCell(3).setCellValue("料号");
            header.createCell(5).setCellValue("采购");
            header.createCell(6).setCellValue("描述");

            // 张三占 3 行（F 列合并），李四占 2 行
            for (int i = 0; i < 5; i++) {
                Row row = sheet.createRow(8 + i);
                row.createCell(0).setCellValue("P" + i);
                row.createCell(3).setCellValue("PN-" + i);
                row.createCell(6).setCellValue("desc-" + i);
            }
            sheet.getRow(8).createCell(5).setCellValue("张三");
            sheet.addMergedRegion(new CellRangeAddress(8, 10, 5, 5));
            sheet.getRow(11).createCell(5).setCellValue("李四");
            sheet.addMergedRegion(new CellRangeAddress(11, 12, 5, 5));

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            return out.toByteArray();
        }
    }

    @Test
    void scan_locatesHeaderAndOwnerColumnEvenWhenNotInC() throws Exception {
        ArrivalPlanArchiveFilter.Scan scan =
                ArrivalPlanArchiveFilter.scan(irregularWorkbook());
        assertEquals(7, scan.headerRowBySheet.get("RD瓶颈（汇总)").intValue(), "表头应定位到第 8 行");
        assertEquals(5, scan.ownerColBySheet.get("RD瓶颈（汇总)").intValue(), "采购列应定位到 F 列");
        assertTrue(scan.owners.contains("张三"));
        assertTrue(scan.owners.contains("李四"));
    }

    @Test
    void filter_respectsMergedOwnerCells() throws Exception {
        byte[] filtered = ArrivalPlanArchiveFilter.filterForViewer(
                irregularWorkbook(), "张三", false, null);
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(filtered))) {
            Sheet sheet = wb.getSheetAt(0);
            // 表头及上方标题区始终可见
            for (int r = 0; r <= 7; r++) {
                Row row = sheet.getRow(r);
                assertTrue(row == null || !row.getZeroHeight(), "第 " + (r + 1) + " 行不应被隐藏");
            }
            // 8~10 行是张三（合并区摊平后每行都算张三）
            for (int r = 8; r <= 10; r++) {
                assertFalse(sheet.getRow(r).getZeroHeight(),
                        "第 " + (r + 1) + " 行属于张三，应可见");
            }
            // 11~12 行是李四
            for (int r = 11; r <= 12; r++) {
                assertTrue(sheet.getRow(r).getZeroHeight(),
                        "第 " + (r + 1) + " 行属于李四，应隐藏");
            }
            // 合并区域本身不能被破坏，否则样式排版会乱
            assertEquals(2, sheet.getMergedRegions().size());
        }
    }

    @Test
    void filter_matchesViewerWithEnglishPrefix() throws Exception {
        // 登录名可能是「Eva 张三」，要和表里的「张三」匹配上
        byte[] filtered = ArrivalPlanArchiveFilter.filterForViewer(
                irregularWorkbook(), "Eva 张三", false, null);
        try (Workbook wb = new XSSFWorkbook(new ByteArrayInputStream(filtered))) {
            Sheet sheet = wb.getSheetAt(0);
            assertFalse(sheet.getRow(8).getZeroHeight(), "中文名应能匹配");
        }
    }
}