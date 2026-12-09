package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Name;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCellFormula;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class ModelProdSalesPlantSheetRenameSupportTest {

    @Test
    void renamesOldSheetAndRewritesFormulas() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet old = wb.createSheet("1000");
            old.createRow(0).createCell(0).setCellValue("1000");
            Sheet other = wb.createSheet("2000");
            Cell keepLonger = other.createRow(0).createCell(0);
            keepLonger.setCellFormula("'1000'!B3+'10000'!B3");
            Sheet group = wb.createSheet("集团汇总");
            Cell sum = group.createRow(0).createCell(0);
            sum.setCellFormula("SUM('1000'!A2,'2000'!A2)");
            Name named = wb.createName();
            named.setNameName("PlantA");
            named.setRefersToFormula("'1000'!A1");

            Map<String, String> map = new LinkedHashMap<String, String>();
            map.put("1000", "苏州");
            ModelProdSalesPlantSheetRenameSupport.apply(wb, map);

            assertNull(wb.getSheet("1000"));
            assertNotNull(wb.getSheet("苏州"));
            assertEquals("1000", old.getRow(0).getCell(0).getStringCellValue());
            assertEquals("苏州!B3+'10000'!B3", keepLonger.getCellFormula());
            assertEquals("SUM(苏州!A2,'2000'!A2)", sum.getCellFormula());
            assertEquals("'苏州'!A1", named.getRefersToFormula());
        }
    }

    @Test
    void leavesBothSheetsWhenNewNameAlreadyExists() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            wb.createSheet("1000");
            wb.createSheet("苏州");
            Row row = wb.getSheet("苏州").createRow(0);
            Cell cell = row.createCell(0);
            cell.setCellFormula("SUM('1000'!A1)");
            Map<String, String> map = new LinkedHashMap<String, String>();
            map.put("1000", "苏州");
            ModelProdSalesPlantSheetRenameSupport.apply(wb, map);
            assertNotNull(wb.getSheet("1000"));
            assertNotNull(wb.getSheet("苏州"));
            assertEquals("SUM('1000'!A1)", cell.getCellFormula());
        }
    }

    @Test
    void renameKeepsLetParameterNames() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFCell cell = (XSSFCell) wb.createSheet("1000").createRow(0).createCell(0);
            CTCellFormula formula = cell.getCTCell().addNewF();
            formula.setStringValue("_xlfn.LET(_xlpm.销,'1000'!A1,_xlpm.销)");
            Map<String, String> map = new LinkedHashMap<String, String>();
            map.put("1000", "苏州");
            ModelProdSalesPlantSheetRenameSupport.apply(wb, map);
            assertNotNull(wb.getSheet("苏州"));
            assertNull(wb.getSheet("1000"));
            String stored = cell.getCTCell().getF().getStringValue();
            assertEquals("_xlfn.LET(_xlpm.销,'苏州'!A1,_xlpm.销)", stored);
        }
    }

    @Test
    void renameProdSalesDataToProjectSurvivesXlpmLet() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFCell cell = (XSSFCell) wb.createSheet("产销数据").createRow(0).createCell(0);
            CTCellFormula formula = cell.getCTCell().addNewF();
            formula.setStringValue("_xlfn.LET(_xlpm.值1,'产销数据'!A2,_xlpm.值1)");
            Sheet other = wb.createSheet("厂别");
            Cell ref = other.createRow(0).createCell(0);
            ref.setCellFormula("'产销数据'!A1");

            ModelProdSalesPlantSheetRenameSupport.renameSheetKeepingFormulas(wb, "产销数据", "项目");

            assertNotNull(wb.getSheet("项目"));
            assertNull(wb.getSheet("产销数据"));
            assertEquals("_xlfn.LET(_xlpm.值1,'项目'!A2,_xlpm.值1)",
                    cell.getCTCell().getF().getStringValue());
            assertEquals("'项目'!A1", ref.getCellFormula());
        }
    }

    @Test
    void replaceDoesNotEatLongerName() {
        String out = ModelProdSalesPlantSheetRenameSupport.replaceSheetRefs(
                "1000!A1+10000!A1+'1000'!B1",
                Arrays.asList(new String[] { "10000", "一万" }, new String[] { "1000", "苏州" }));
        assertEquals("'苏州'!A1+'一万'!A1+'苏州'!B1", out);
    }
}
