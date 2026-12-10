package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 生成产销的分厂表不写上部四块，表头仍在原行。 */
class ModelProdSalesPlantTopTotalSkipTest {

    @Test
    void plantSheetLeavesUpperTotalBlank() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            ModelProdSalesSheetBuilder.buildOutputSheet(
                    wb, "1000", Collections.singletonList(Integer.valueOf(2026)),
                    false, true, Collections.emptyList(),
                    null, null, null, null, null, null);
            Sheet sheet = wb.getSheet("1000");
            int cat = ModelProdSalesLayout.colItem();
            assertBlank(sheet, 1, cat);
            int header0 = ModelProdSalesLayout.rowHeader() - 1;
            Row header = sheet.getRow(header0);
            assertEquals("类别", header.getCell(cat).getStringCellValue());
        }
    }

    private static void assertBlank(Sheet sheet, int row0, int col) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            return;
        }
        Cell cell = row.getCell(col);
        if (cell == null || cell.getCellType() == CellType.BLANK) {
            return;
        }
        String text = cell.getCellType() == CellType.STRING ? cell.getStringCellValue() : cell.toString();
        assertTrue(text == null || text.trim().isEmpty(), text);
    }
}
