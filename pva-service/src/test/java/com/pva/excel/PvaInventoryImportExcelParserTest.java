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
    void parseRows_attachesYellowSnapshotAndIgnoresProjectForIdentity() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("PVA_Inventory");
            sheet.createRow(0);
            Row db = sheet.createRow(1);
            db.createCell(2).setCellValue("Plant");
            db.createCell(4).setCellValue("MaterialNo");
            db.createCell(6).setCellValue("StorageLocation");
            db.createCell(29).setCellValue("ProjectName");
            db.createCell(33).setCellValue("Remark");
            Row header = sheet.createRow(2);
            header.createCell(2).setCellValue("工厂");
            header.createCell(4).setCellValue("物料号");
            header.createCell(6).setCellValue("仓库");
            header.createCell(8).setCellValue("数量");
            header.createCell(29).setCellValue("项目");
            header.createCell(33).setCellValue("备注");
            Row data = sheet.createRow(3);
            data.createCell(2).setCellValue("1000");
            data.createCell(4).setCellValue("162-1146");
            data.createCell(6).setCellValue("W002");
            data.createCell(8).setCellValue(100);
            data.createCell(29).setCellValue("PIC Wafer Qual");
            data.createCell(33).setCellValue("Test 1");
            Sheet snap = wb.createSheet("_PVA_Snap");
            Row snapRow = snap.createRow(3);
            snapRow.createCell(0).setCellValue("1000");
            snapRow.createCell(1).setCellValue("162-1146");
            snapRow.createCell(2).setCellValue("W002");
            snapRow.createCell(3).setCellValue("PIC Wafer Qual");
            snapRow.createCell(7).setCellValue("");

            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            List<Map<String, String>> rows = PvaInventoryImportExcelParser.parseRows(
                    new ByteArrayInputStream(out.toByteArray()));
            assertEquals(1, rows.size());
            assertEquals("1", rows.get(0).get("__hasSnap"));
            assertEquals("PIC Wafer Qual", rows.get(0).get("__snap:ProjectName"));
            assertEquals("", rows.get(0).get("__snap:Remark"));
            assertEquals("Test 1", rows.get(0).get("备注"));
            assertEquals("100", rows.get(0).get("数量"));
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
