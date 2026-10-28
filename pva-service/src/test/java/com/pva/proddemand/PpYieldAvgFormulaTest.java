package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpYieldAvgFormulaTest {

    @Test
    void avgFormulaSpansAllWeekColumns() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("良率");
            sh.createRow(1).createCell(5).setCellValue("2026/1/1");
            Row header = sh.createRow(2);
            header.createCell(4).setCellValue("AVG");
            header.createCell(5).setCellValue("2026/1/1");
            header.createCell(6).setCellValue("2026/1/8");
            sh.createRow(3).createCell(5).setCellValue(0.8);
            sh.getRow(3).createCell(6).setCellValue(0.9);

            PpExportSheetStyles.writeYieldAvgFormulas(sh, 3, 4, 4, -1);
            Cell avg = sh.getRow(3).getCell(4);
            assertEquals(CellType.FORMULA, avg.getCellType());
            String f = avg.getCellFormula().toUpperCase(java.util.Locale.ROOT);
            assertTrue(f.contains("AVERAGE(F4:G4)"), f);
        }
    }
}
