package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BottleneckBundledTemplateResourceTest {

    @Test
    void installEmbedCopiesHeaderStylesFromXlsx() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet wsUser = wb.createSheet(BottleneckConstants.USER_SHEET_NAME);
            assertTrue(BottleneckBundledTemplateResource.installEmbed(wsUser, wb));
            int r = BottleneckExcelUtils.layoutRow(BottleneckConstants.ROW_HDR) - 1;
            int c = BottleneckExcelUtils.layoutCol(BottleneckConstants.COL_PN) - 1;
            Cell cell = wsUser.getRow(r).getCell(c);
            assertEquals("BOM料号", cell.getStringCellValue());
            Font font = wb.getFontAt(cell.getCellStyle().getFontIndex());
            assertTrue(font.getBold(), "表头应为粗体");
            assertNotNull(cell.getCellStyle().getFillForegroundColorColor());
            assertEquals(BorderStyle.THIN, cell.getCellStyle().getBorderTop());
            assertEquals(BorderStyle.THIN, cell.getCellStyle().getBorderBottom());
            assertEquals(BorderStyle.THIN, cell.getCellStyle().getBorderLeft());
            assertEquals(BorderStyle.THIN, cell.getCellStyle().getBorderRight());
        }
    }
}
