package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesProjectBottleneckLockTest {

    @Test
    void bottleneckWeeks_fromAnchorMonth_areGrayAndLocked_formulaStays() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet sheet = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            int header0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
            Row header = sheet.createRow(header0);
            header.createCell(0).setCellValue("业务分类");
            header.createCell(1).setCellValue("26/9/1");
            header.createCell(2).setCellValue("26/10/1");
            header.createCell(3).setCellValue("26/10/8");

            Row bottleneck = sheet.createRow(header0 + 1);
            bottleneck.createCell(0).setCellValue("瓶颈物料");
            bottleneck.createCell(1).setCellFormula("1+1");
            bottleneck.createCell(2).setCellFormula("SUM(1,2)");
            bottleneck.createCell(3).setCellFormula("3+4");

            Row sales = sheet.createRow(header0 + 2);
            sales.createCell(0).setCellValue("销售预测（1000）");
            sales.createCell(2).setCellValue(20);

            int locked = ModelProdSalesProjectBottleneckRollupSupport.grayLockCurrentAndLaterWeeks(
                    sheet, YearMonth.of(2026, 10));
            assertEquals(3, locked);
            assertTrue(sheet.isSheetLocked());

            assertEquals(CellType.FORMULA, bottleneck.getCell(1).getCellType());
            assertEquals("1+1", bottleneck.getCell(1).getCellFormula());
            assertTrue(bottleneck.getCell(1).getCellStyle().getLocked(), "瓶颈物料整行都不能填");
            assertEquals(FillPatternType.SOLID_FOREGROUND, bottleneck.getCell(1).getCellStyle().getFillPattern());

            assertEquals("SUM(1,2)", bottleneck.getCell(2).getCellFormula());
            assertTrue(bottleneck.getCell(2).getCellStyle().getLocked());
            assertEquals(FillPatternType.SOLID_FOREGROUND, bottleneck.getCell(2).getCellStyle().getFillPattern());
            assertTrue(bottleneck.getCell(3).getCellStyle().getLocked());

            assertFalse(sales.getCell(2).getCellStyle().getLocked(), "其它行仍可填写");
            assertTrue(((org.apache.poi.xssf.usermodel.XSSFCellStyle) sales.getCell(2).getCellStyle())
                    .getCoreXf().getApplyProtection(), "必须写明不锁定，否则 Excel 仍禁止填写");
            assertFalse(sheet.getColumnStyle(1).getLocked(), "还没填过的周格也要能填");
            assertFalse(bottleneck.getCell(0).getCellStyle().getLocked(), "业务分类格不锁");

            int again = ModelProdSalesProjectBottleneckRollupSupport.grayLockCurrentAndLaterWeeks(
                    sheet, YearMonth.of(2026, 10));
            assertEquals(3, again);
            assertEquals("SUM(1,2)", bottleneck.getCell(2).getCellFormula());
        }
    }
}
