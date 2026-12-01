package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ModelProdSalesHeaderLayoutMigratorTest {

    @Test
    void oldSheetFollowsCurrentHeadersAndKeepsNumbers() {
        String[] headers = ModelProdSalesHeaderCatalog.plantFixedHeaders();
        int projectCol = indexOf(headers, "项目号");
        int monthCol = headers.length;
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("1000");
            Row head = sheet.createRow(0);
            head.createCell(0).setCellValue("项目代码");
            head.createCell(1).setCellValue("部门");
            head.createCell(2).setCellValue("2026-01");
            Row data = sheet.createRow(1);
            data.createCell(0).setCellValue(42d);
            data.createCell(1).setCellFormula("A2");

            assertEquals(1, ModelProdSalesHeaderLayoutMigrator.apply(wb));

            assertEquals("部门", sheet.getRow(0).getCell(0).getStringCellValue());
            assertEquals("项目号", sheet.getRow(0).getCell(projectCol).getStringCellValue());
            assertEquals("2026-01", sheet.getRow(0).getCell(monthCol).getStringCellValue());
            assertEquals(42d, sheet.getRow(1).getCell(projectCol).getNumericCellValue(), 0d);
            assertEquals(CellType.FORMULA, sheet.getRow(1).getCell(0).getCellType());
            assertEquals(CellReference.convertNumToColString(projectCol) + "2",
                    sheet.getRow(1).getCell(0).getCellFormula());
            assertNull(sheet.getRow(1).getCell(1));
        } catch (Exception ex) {
            throw new RuntimeException(ex);
        }
    }

    private static int indexOf(String[] headers, String name) {
        for (int i = 0; i < headers.length; i++) {
            if (name.equals(headers[i])) {
                return i;
            }
        }
        return -1;
    }
}
