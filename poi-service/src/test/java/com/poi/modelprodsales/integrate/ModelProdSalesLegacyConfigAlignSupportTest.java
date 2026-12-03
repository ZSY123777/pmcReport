package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import com.poi.modelprodsales.ModelProdSalesPlantConfigSupport;
import com.poi.modelprodsales.ModelProdSalesTopLayout;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesLegacyConfigAlignSupportTest {

    @AfterEach
    void reset() {
        ModelProdSalesTopLayout.useForTest(null);
        ModelProdSalesPlantConfigSupport.useFormerNamesForTest(null);
    }

    @Test
    void tallerTopMovesDataAndCrossSheetFormula() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            int oldHeader = ModelProdSalesLayout.rowHeader() - 1;
            Sheet plant = wb.createSheet("1000");
            writePlantHeader(plant, oldHeader);
            plant.createRow(oldHeader + 1).createCell(0).setCellValue(3d);
            Sheet side = wb.createSheet("旁证");
            side.createRow(0).createCell(0).setCellFormula("'1000'!A" + (oldHeader + 2));

            useExtraDept();
            int moved = ModelProdSalesLayout.rowHeader() - 1;
            ModelProdSalesLegacyConfigAlignSupport.align(wb, false, false);

            assertEquals("部门", plant.getRow(moved).getCell(0).getStringCellValue());
            assertEquals(3d, plant.getRow(moved + 1).getCell(0).getNumericCellValue(), 0.001);
            assertEquals("'1000'!A" + (moved + 2), side.getRow(0).getCell(0).getCellFormula());
            assertTrue(moved > oldHeader);
        }
    }

    @Test
    void shorterTopPullsDataUpWithoutRefError() throws Exception {
        useExtraDept();
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            int tall = ModelProdSalesLayout.rowHeader() - 1;
            Sheet plant = wb.createSheet("1000");
            writePlantHeader(plant, tall);
            plant.createRow(tall + 1).createCell(0).setCellValue(8d);
            Sheet side = wb.createSheet("旁证");
            side.createRow(0).createCell(0).setCellFormula("'1000'!A" + (tall + 2));

            ModelProdSalesTopLayout.useForTest(null);
            int moved = ModelProdSalesLayout.rowHeader() - 1;
            ModelProdSalesLegacyConfigAlignSupport.align(wb, false, false);

            assertEquals("部门", plant.getRow(moved).getCell(0).getStringCellValue());
            assertEquals(8d, plant.getRow(moved + 1).getCell(0).getNumericCellValue(), 0.001);
            String formula = side.getRow(0).getCell(0).getCellFormula();
            assertEquals("'1000'!A" + (moved + 2), formula);
            assertTrue(!formula.contains("#REF!"));
        }
    }

    @Test
    void bothPlantSheetsKeepTabsAndRetargetFormulas() throws Exception {
        Map<String, String> former = new LinkedHashMap<String, String>();
        former.put("旧厂", "1000");
        ModelProdSalesPlantConfigSupport.useFormerNamesForTest(former);
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            wb.createSheet("旧厂");
            wb.createSheet("1000");
            Sheet side = wb.createSheet("旁证");
            side.createRow(0).createCell(0).setCellFormula("'旧厂'!B2");

            ModelProdSalesLegacyConfigAlignSupport.align(wb, false, false);

            assertNotNull(wb.getSheet("旧厂"));
            assertNotNull(wb.getSheet("1000"));
            assertEquals("'1000'!B2", side.getRow(0).getCell(0).getCellFormula());
        }
    }

    private static void useExtraDept() {
        ArrayList<String> depts = new ArrayList<String>(Arrays.asList(ModelProdSalesLayout.DEPT_TOTAL_NAMES));
        depts.add("试制");
        ModelProdSalesTopLayout.useForTest(ModelProdSalesTopLayout.normalize(
                Arrays.asList(ModelProdSalesLayout.GROUP_TOTAL_LABELS),
                depts,
                Arrays.asList(ModelProdSalesLayout.DEPT_TOTAL_LABELS)));
    }

    private static void writePlantHeader(Sheet sheet, int row0) {
        String[] headers = ModelProdSalesHeaderCatalog.plantFixedHeaders();
        Row head = sheet.createRow(row0);
        for (int i = 0; i < headers.length; i++) {
            head.createCell(i).setCellValue(headers[i]);
        }
        head.createCell(headers.length).setCellValue("2026-01");
    }
}
