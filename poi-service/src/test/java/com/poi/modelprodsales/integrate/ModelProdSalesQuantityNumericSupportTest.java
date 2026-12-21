package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesQuantityNumericSupportTest {

    @Test
    void isQuantityBiz_matchesSalesAndBottleneckLabels() {
        assertTrue(ModelProdSalesQuantityNumericSupport.isQuantityBiz("销售预测"));
        assertTrue(ModelProdSalesQuantityNumericSupport.isQuantityBiz("销售预测（1000）"));
        assertTrue(ModelProdSalesQuantityNumericSupport.isQuantityBiz("瓶颈物料"));
        assertTrue(ModelProdSalesQuantityNumericSupport.isQuantityBiz("瓶颈投产-物料"));
        assertFalse(ModelProdSalesQuantityNumericSupport.isQuantityBiz("PMC回复出货"));
        assertFalse(ModelProdSalesQuantityNumericSupport.isQuantityBiz("光学良率"));
    }

    @Test
    void applySheet_coercesTextNumbersAndForcesQtyFormat() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet sheet = wb.createSheet(ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME);
            Row header = sheet.createRow(0);
            header.createCell(0).setCellValue("业务分类");
            header.createCell(1).setCellValue("2026-12");
            header.createCell(2).setCellValue("26/12/1");

            CellStyle textStyle = wb.createCellStyle();
            DataFormat df = wb.createDataFormat();
            textStyle.setDataFormat(df.getFormat("@"));

            Row sales = sheet.createRow(1);
            sales.createCell(0).setCellValue("销售预测（1000）");
            Cell textNum = sales.createCell(1);
            textNum.setCellStyle(textStyle);
            textNum.setCellValue("1,234");
            Cell week = sales.createCell(2);
            week.setCellStyle(textStyle);
            week.setCellValue("56");

            Row bottleneck = sheet.createRow(2);
            bottleneck.createCell(0).setCellValue("瓶颈物料");
            Cell bn = bottleneck.createCell(1);
            bn.setCellStyle(textStyle);
            bn.setCellValue("78");

            Row other = sheet.createRow(3);
            other.createCell(0).setCellValue("PMC回复出货");
            Cell otherCell = other.createCell(1);
            otherCell.setCellStyle(textStyle);
            otherCell.setCellValue("99");

            int fixed = ModelProdSalesQuantityNumericSupport.applySheet(sheet);
            assertTrue(fixed >= 3, "expected text numbers coerced");

            assertEquals(CellType.NUMERIC, sales.getCell(1).getCellType());
            assertEquals(1234d, sales.getCell(1).getNumericCellValue(), 0.001d);
            assertEquals("#,##0;-#,##0;\"-\"", sales.getCell(1).getCellStyle().getDataFormatString());

            assertEquals(CellType.NUMERIC, sales.getCell(2).getCellType());
            assertEquals(56d, sales.getCell(2).getNumericCellValue(), 0.001d);

            assertEquals(CellType.NUMERIC, bottleneck.getCell(1).getCellType());
            assertEquals(78d, bottleneck.getCell(1).getNumericCellValue(), 0.001d);

            // 非数量行：文本格式与文本值保持
            assertEquals(CellType.STRING, other.getCell(1).getCellType());
            assertEquals("99", other.getCell(1).getStringCellValue());
        }
    }
}
