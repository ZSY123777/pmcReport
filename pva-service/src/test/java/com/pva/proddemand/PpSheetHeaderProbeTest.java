package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpSheetHeaderProbeTest {

    /** 用户原始模版：第 1 行填写规则、第 2 行月份带、第 3 行表头、第 4 行起数据。 */
    @Test
    void findsHeaderOnThirdRowOfFullTemplate() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("良率");
            Row rules = sheet.createRow(0);
            rules.createCell(2).setCellValue("填写规则：1、B-C辅助列下拉公式；2、Output根据制程周期填写公式");
            Row band = sheet.createRow(1);
            band.createCell(15).setCellValue(java.sql.Date.valueOf(LocalDate.of(2026, 1, 1)));
            Row header = sheet.createRow(2);
            header.createCell(2).setCellValue("PC");
            header.createCell(4).setCellValue("PC");
            header.createCell(13).setCellValue("Item");
            header.createCell(14).setCellValue("AVG");
            header.createCell(15).setCellValue(" 2026/1/1 ");

            assertEquals(3, PpSheetHeaderProbe.findYieldHeaderRow1(sheet));
            assertEquals(3, PpSheetHeaderProbe.findDetailHeaderRow1(sheet));
        }
    }

    /** 导出后的瘦身文件：第 1 行就是表头。 */
    @Test
    void keepsHeaderOnFirstRowOfSlimFile() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("投产明细（填写）");
            Row header = sheet.createRow(0);
            header.createCell(1).setCellValue("PC");
            header.createCell(11).setCellValue("Item");
            header.createCell(12).setCellValue(" 2026/11/1 ");

            assertEquals(1, PpSheetHeaderProbe.findDetailHeaderRow1(sheet));
        }
    }

    /** 说明行里出现 Item 字样但缺 PC 时不能被当成表头。 */
    @Test
    void ignoresNotesRowWithoutPcColumn() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("良率");
            Row rules = sheet.createRow(0);
            rules.createCell(1).setCellValue("Item 列请勿修改");
            Row header = sheet.createRow(2);
            header.createCell(2).setCellValue("PC");
            header.createCell(13).setCellValue("Item");

            assertEquals(3, PpSheetHeaderProbe.findYieldHeaderRow1(sheet));
        }
    }

    /** 表头行决定数据起始行，表尾「以上填充」也按新起点截断。 */
    @Test
    void dataStartFollowsProbedHeaderRow() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("投产明细（填写）");
            sheet.createRow(0).createCell(2).setCellValue("填写规则");
            sheet.createRow(1);
            Row header = sheet.createRow(2);
            header.createCell(2).setCellValue("PC");
            header.createCell(11).setCellValue("Item");
            sheet.createRow(3).createCell(11).setCellValue("Plan Input");
            sheet.createRow(4).createCell(2).setCellValue("以上填充");

            Row headerRow = sheet.getRow(PpSheetHeaderProbe.findDetailHeaderRow1(sheet) - 1);
            PpSheetLayout layout = PpSheetLayout.forYieldOrDetailHeader(headerRow);
            int dataStart0 = PpSheetHeaderProbe.findDetailHeaderRow1(sheet);
            assertEquals(3, dataStart0);
            assertEquals(3, PpDetailImportBounds.lastImportableRow0(sheet, layout, dataStart0));
            assertTrue(PpDetailImportBounds.isFooterMarkerRow(sheet.getRow(4), layout));
            assertFalse(PpDetailImportBounds.isFooterMarkerRow(sheet.getRow(3), layout));
        }
    }
}