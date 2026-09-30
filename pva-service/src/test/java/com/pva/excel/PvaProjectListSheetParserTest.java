package com.pva.excel;

import com.pva.service.PvaProjectListService;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PvaProjectListSheetParserTest {

    @Test
    void parseRows_readsProjectListSheet() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet inv = wb.createSheet("PVA_Inventory");
            Row invHeader = inv.createRow(2);
            invHeader.createCell(0).setCellValue("工厂");
            invHeader.createCell(1).setCellValue("物料号");
            invHeader.createCell(2).setCellValue("仓库");
            Row invData = inv.createRow(3);
            invData.createCell(0).setCellValue("1000");
            invData.createCell(1).setCellValue("M1");
            invData.createCell(2).setCellValue("0001");

            Sheet pl = wb.createSheet("项目清单");
            Row h = pl.createRow(0);
            h.createCell(0).setCellValue("代码");
            h.createCell(1).setCellValue("MC");
            h.createCell(2).setCellValue("PC");
            h.createCell(3).setCellValue("名称");
            Row d = pl.createRow(1);
            d.createCell(0).setCellValue("P001");
            d.createCell(1).setCellValue("张三");
            d.createCell(2).setCellValue("李四");
            d.createCell(3).setCellValue("演示项目");

            List<Map<String, String>> rows = PvaProjectListSheetParser.parseRows(wb);
            assertEquals(1, rows.size());
            assertEquals("P001", rows.get(0).get("代码"));
            assertEquals("张三", rows.get(0).get("MC"));
            assertEquals("李四", rows.get(0).get("PC"));
        }
    }

    @Test
    void parseWorkbook_readsInventoryAndProjectList() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet inv = wb.createSheet("PVA_Inventory");
            inv.createRow(0);
            Row db = inv.createRow(1);
            db.createCell(1).setCellValue("MaterialNo");
            Row invHeader = inv.createRow(2);
            invHeader.createCell(0).setCellValue("工厂");
            invHeader.createCell(1).setCellValue("物料号");
            invHeader.createCell(2).setCellValue("仓库");
            Row invData = inv.createRow(3);
            invData.createCell(0).setCellValue("1000");
            invData.createCell(1).setCellValue("MAT-X");
            invData.createCell(2).setCellValue("0001");

            Sheet pl = wb.createSheet("项目清单");
            Row h = pl.createRow(0);
            h.createCell(0).setCellValue("项目号");
            h.createCell(1).setCellValue("MC");
            Row d = pl.createRow(1);
            d.createCell(0).setCellValue("500000");
            d.createCell(1).setCellValue("admin");

            java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
            wb.write(out);
            PvaInventoryImportExcelParser.ParsedWorkbook parsed = PvaInventoryImportExcelParser.parseWorkbook(
                    new java.io.ByteArrayInputStream(out.toByteArray()));
            assertEquals(1, parsed.inventoryRows.size());
            assertEquals("MAT-X", parsed.inventoryRows.get(0).get("物料号"));
            assertEquals(1, parsed.projectListRows.size());
            assertEquals("500000", parsed.projectListRows.get(0).get("项目号"));
        }
    }

    @Test
    void editableSheetHeaders_excludesKeys() {
        assertTrue(PvaProjectListService.editableSheetHeaders().contains("名称"));
        assertTrue(PvaProjectListService.editableSheetHeaders().contains("MC"));
        assertTrue(PvaProjectListService.editableSheetHeaders().contains("PC"));
        assertTrue(!PvaProjectListService.editableSheetHeaders().contains("项目号"));
        assertTrue(!PvaProjectListService.editableSheetHeaders().contains("代码"));
    }
}
