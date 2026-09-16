package com.pva.excel;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class PvaInventoryImportExcelParserTest {

    @Test
    void parseRows_readsMacroExportLayout() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("PVA_Inventory");
            sheet.createRow(0);
            Row db = sheet.createRow(1);
            db.createCell(0).setCellValue("Plant");
            db.createCell(1).setCellValue("MaterialNo");
            db.createCell(2).setCellValue("StorageLocation");
            db.createCell(3).setCellValue("ProjectName");
            Row header = sheet.createRow(2);
            header.createCell(0).setCellValue("工厂");
            header.createCell(1).setCellValue("物料号");
            header.createCell(2).setCellValue("仓库");
            header.createCell(3).setCellValue("项目");
            Row data = sheet.createRow(3);
            data.createCell(0).setCellValue("1000");
            data.createCell(1).setCellValue("MAT001");
            data.createCell(2).setCellValue("0001");
            data.createCell(3).setCellValue("测试项目");

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            List<Map<String, String>> rows = PvaInventoryImportExcelParser.parseRows(new ByteArrayInputStream(out.toByteArray()));
            assertFalse(rows.isEmpty());
            assertEquals("MAT001", rows.get(0).get("物料号"));
            assertEquals("测试项目", rows.get(0).get("项目"));
        }
    }

    @Test
    void parseRows_readsLegacyDbRowBelowHeader() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("PVA_Inventory");
            sheet.createRow(0);
            Row header = sheet.createRow(1);
            header.createCell(0).setCellValue("工厂");
            header.createCell(1).setCellValue("物料号");
            header.createCell(2).setCellValue("仓库");
            Row db = sheet.createRow(2);
            db.createCell(0).setCellValue("Plant");
            db.createCell(1).setCellValue("MaterialNo");
            db.createCell(2).setCellValue("StorageLocation");
            Row data = sheet.createRow(3);
            data.createCell(0).setCellValue("1000");
            data.createCell(1).setCellValue("LEG001");
            data.createCell(2).setCellValue("0001");

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            List<Map<String, String>> rows = PvaInventoryImportExcelParser.parseRows(
                    new ByteArrayInputStream(out.toByteArray()));
            assertEquals(1, rows.size());
            assertEquals("LEG001", rows.get(0).get("物料号"));
        }
    }

    @Test
    void parseRows_skipsDbFieldRowAndSnapshotNoise() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("PVA_Inventory");
            sheet.createRow(0);
            Row db = sheet.createRow(1);
            db.createCell(0).setCellValue("Plant");
            db.createCell(1).setCellValue("MaterialNo");
            db.createCell(2).setCellValue("StorageLocation");
            Row header = sheet.createRow(2);
            header.createCell(0).setCellValue("工厂");
            header.createCell(1).setCellValue("物料号");
            header.createCell(2).setCellValue("仓库");
            header.createCell(40).setCellValue("快照");
            Row data = sheet.createRow(3);
            data.createCell(0).setCellValue("1000");
            data.createCell(1).setCellValue("MAT001");
            data.createCell(2).setCellValue("0001");
            data.createCell(40).setCellValue("noise-only");

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            List<Map<String, String>> rows = PvaInventoryImportExcelParser.parseRows(
                    new ByteArrayInputStream(out.toByteArray()));
            assertEquals(1, rows.size());
            assertEquals("MAT001", rows.get(0).get("物料号"));
        }
    }
}
