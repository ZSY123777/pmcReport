package com.poi.modelprodsales.integrate;

import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCol;

import java.time.YearMonth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesHistoryWeekFoldSupportTest {

    @Test
    void shiftKeepsTwoGroupsAndPutsButtonOnVisibleColumn() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet sheet = wb.createSheet("项目");
            sheet.createRow(0);
            sheet.getRow(0).createCell(0).setCellValue("部门");
            sheet.getRow(0).createCell(1).setCellValue("业务分类");
            sheet.getRow(0).createCell(2).setCellValue(ModelProdSalesLayout.weekHeaderText(2026, 11, 0));
            sheet.getRow(0).createCell(3).setCellValue(ModelProdSalesLayout.weekHeaderText(2026, 12, 0));
            sheet.getRow(0).createCell(4).setCellValue(ModelProdSalesLayout.weekHeaderText(2027, 1, 0));

            ModelProdSalesLayout.setPeriodAnchor(YearMonth.of(2027, 1));
            try {
                ModelProdSalesHistoryWeekFoldSupport.shiftWeekGroupToAnchor(sheet, 0);
            } finally {
                ModelProdSalesLayout.clearPeriodAnchor();
            }

            assertEquals(1, sheet.getCTWorksheet().sizeOfColsArray());
            CTCol dept = col(sheet, 1);
            CTCol biz = col(sheet, 2);
            CTCol nov = col(sheet, 3);
            CTCol dec = col(sheet, 4);
            CTCol jan = col(sheet, 5);
            assertEquals(1, dept.getOutlineLevel());
            assertFalse(dept.getHidden());
            assertFalse(biz.isSetOutlineLevel() && biz.getOutlineLevel() > 0);
            assertFalse(biz.getHidden());
            assertEquals(2, nov.getOutlineLevel());
            assertTrue(nov.getHidden());
            assertTrue(nov.getCollapsed());
            assertEquals(2, dec.getOutlineLevel());
            assertTrue(dec.getHidden());
            assertFalse(dec.isSetCollapsed() && dec.getCollapsed());
            assertFalse(jan.getHidden());
            assertFalse(jan.isSetCollapsed() && jan.getCollapsed());
            assertFalse(jan.isSetOutlineLevel() && jan.getOutlineLevel() > 0);
        }
    }

    private static CTCol col(XSSFSheet sheet, long excelCol) {
        for (CTCol col : sheet.getCTWorksheet().getColsArray(0).getColList()) {
            if (col.getMin() <= excelCol && col.getMax() >= excelCol) {
                return col;
            }
        }
        throw new AssertionError("缺少列 " + excelCol);
    }
}
