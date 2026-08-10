package com.poi.modelprodsales;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.time.YearMonth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 下载空模板：标识列须为文本格式 {@code @}，避免 Excel 把「1-2」等项目代码当成日期。
 */
class ModelProdSalesTemplateFormatsTest {

    private static final DataFormatter FMT = new DataFormatter();

    @Test
    void emptyMasterTemplate_projectCodeColumnIsText() throws Exception {
        byte[] bytes = ModelProdSalesPersonalDateTemplateSupport.buildEmptyMasterTemplate();
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheet(ModelProdSalesConstants.SHEET_MASTER_DATA);
            int projectCol = indexOfHeader(sheet, "项目代码");
            assertTrue(projectCol >= 0, "须有「项目代码」列");

            Cell data = sheet.getRow(1).getCell(projectCol);
            assertEquals("@", data.getCellStyle().getDataFormatString());

            data.setCellValue("1-2");
            assertEquals("1-2", FMT.formatCellValue(data));

            Cell headerCell = sheet.getRow(0).getCell(projectCol);
            assertEquals(FillPatternType.SOLID_FOREGROUND, headerCell.getCellStyle().getFillPattern());
        }
    }

    @Test
    void publicPcsTemplate_projectNoColumnIsText() throws Exception {
        byte[] bytes = ModelProdSalesPublicSheetSupport.buildHeaderOnlyWorkbook(
                ModelProdSalesConstants.SHEET_PCS_DP_DETAIL,
                ModelProdSalesConstants.PCS_DP_DETAIL_HEADERS);
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheetAt(0);
            int col = indexOfHeader(sheet, "项目号");
            assertTrue(col >= 0);
            Cell data = sheet.getRow(1).getCell(col);
            assertEquals("@", data.getCellStyle().getDataFormatString());
            data.setCellValue("3/4");
            assertEquals("3/4", FMT.formatCellValue(data));
            assertEquals(FillPatternType.SOLID_FOREGROUND, sheet.getRow(0).getCell(col).getCellStyle().getFillPattern());
        }
    }

    @Test
    void headerOnlyDateTemplate_fixedColumnsDefaultToText() throws Exception {
        byte[] bytes = ModelProdSalesPersonalDateTemplateSupport.buildHeaderOnlyDateTemplate(
                YearMonth.of(2026, 7));
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheet(ModelProdSalesConstants.SHEET_PROD_SALES_DATA);
            Row header = sheet.getRow(ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1);
            int projectCol = -1;
            for (int i = 0; i < header.getLastCellNum(); i++) {
                Cell c = header.getCell(i);
                if (c != null && "项目代码".equals(c.getStringCellValue())) {
                    projectCol = i;
                    break;
                }
            }
            assertTrue(projectCol >= 0, "产销数据模板须有「项目代码」列");
            CellStyle colStyle = sheet.getColumnStyle(projectCol);
            assertTrue(colStyle != null && "@".equals(colStyle.getDataFormatString()),
                    "项目代码列默认样式应为文本 @");
        }
    }

    private static int indexOfHeader(Sheet sheet, String name) {
        Row header = sheet.getRow(0);
        if (header == null) {
            return -1;
        }
        for (int i = 0; i < header.getLastCellNum(); i++) {
            Cell c = header.getCell(i);
            if (c != null && name.equals(c.getStringCellValue())) {
                return i;
            }
        }
        return -1;
    }
}
