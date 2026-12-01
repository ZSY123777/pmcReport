package com.poi.modelprodsales.lab;

import com.poi.modelprodsales.integrate.ModelProdSalesCellReader;
import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.time.YearMonth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesLabTemplateFactoryTest {

    @Test
    void seedMatchesOfficialPlantLayout() throws Exception {
        byte[] bytes = ModelProdSalesLabTemplateFactory.buildSeed();
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet layout = wb.getSheet(ModelProdSalesLabTemplateFactory.SHEET_LAYOUT);
            assertNotNull(layout);
            int header = ModelProdSalesLabStyleApplier.findHeaderRow(layout);
            assertEquals(ModelProdSalesLayout.rowHeader() - 1, header);

            Row headerRow = layout.getRow(header);
            assertEquals("总生产周期", text(headerRow, 17));
            assertEquals("PIC版本", text(headerRow, ModelProdSalesLayout.COL_PIC_VERSION));
            assertEquals("类别", text(headerRow, ModelProdSalesLayout.COL_ITEM));
            assertEquals("部门", text(headerRow, 0));
            assertTrue(hasText(headerRow, "2026-01"));
            assertTrue(hasText(headerRow, "Total"));
            assertTrue(hasText(headerRow, "备注"));
            YearMonth now = YearMonth.now();
            String week = ModelProdSalesLayout.weekHeaderText(now.getYear(), now.getMonthValue(), 0);
            assertTrue(hasText(headerRow, week), week);

            Row group = layout.getRow(ModelProdSalesLayout.rowWeekGroup() - 1);
            assertNotNull(group);
            assertTrue(rowContains(group, "Jan-26") || rowContains(group, ModelProdSalesLayout.periodLabel(now.getYear(), now.getMonthValue())));

            assertEquals("销售预测", ModelProdSalesCellReader.read(layout, 1, ModelProdSalesLayout.COL_ITEM));
            assertEquals("RD", ModelProdSalesCellReader.read(layout, ModelProdSalesLayout.rowDataStart() - 1, 0));
            assertEquals("2777", ModelProdSalesCellReader.read(layout, ModelProdSalesLayout.rowDataStart() - 1, 7));
            assertTrue(layout.getRow(1).getCell(1).getStringCellValue().startsWith("Total-"));

            Cell month = headerRow.getCell(ModelProdSalesLayout.COL_ITEM + 1);
            assertEquals("2026-01", month.getStringCellValue());
            int data0 = ModelProdSalesLayout.rowDataStart() - 1;
            Cell dataMonth = layout.getRow(data0).getCell(ModelProdSalesLayout.COL_ITEM + 1);
            assertEquals(CellType.FORMULA, dataMonth.getCellType());
            assertTrue(dataMonth.getCellFormula().toUpperCase().contains("SUM"));
        }
    }

    private static String text(Row row, int col) {
        Cell cell = row.getCell(col);
        return cell == null ? "" : String.valueOf(cell.getStringCellValue());
    }

    private static boolean hasText(Row row, String want) {
        return rowContains(row, want);
    }

    private static boolean rowContains(Row row, String want) {
        if (row == null) {
            return false;
        }
        short last = row.getLastCellNum();
        for (int c = 0; c < last; c++) {
            Cell cell = row.getCell(c);
            if (cell != null && cell.getCellType() == CellType.STRING && want.equals(cell.getStringCellValue())) {
                return true;
            }
        }
        return false;
    }
}
