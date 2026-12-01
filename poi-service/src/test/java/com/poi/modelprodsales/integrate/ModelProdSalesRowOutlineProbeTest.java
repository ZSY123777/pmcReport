package com.poi.modelprodsales.integrate;

import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ModelProdSalesRowOutlineProbeTest {

    @Test
    void rowOutline_topBlankCollapsible_projectDataAlwaysVisible() throws Exception {
        byte[] bytes;
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet sheet = wb.createSheet("t");
            for (int r = 0; r <= 40; r++) {
                XSSFRow row = sheet.createRow(r);
                row.createCell(0).setCellValue("r" + (r + 1));
            }
            sheet.addMergedRegion(new CellRangeAddress(11, 18, 0, 0));
            sheet.addMergedRegion(new CellRangeAddress(19, 26, 0, 0));

            ModelProdSalesColumnMap cols = new ModelProdSalesColumnMap(List.of(2026));
            ModelProdSalesColumnGrouping.apply(sheet, cols);

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            wb.write(bos);
            bytes = bos.toByteArray();
        }

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            XSSFSheet sheet = wb.getSheetAt(0);
            assertTrue(sheet.getDisplayGuts());
            assertEquals(1, sheet.getCTWorksheet().getSheetFormatPr().getOutlineLevelRow());
            assertTrue(sheet.getCTWorksheet().getSheetViews().getSheetViewArray(0).getShowOutlineSymbols());

            int topLast = ModelProdSalesLayout.rowReconcile() - 2;
            for (int r = 0; r <= topLast; r++) {
                XSSFRow row = sheet.getRow(r);
                assertNotNull(row, "blank row " + (r + 1));
                assertEquals(1, row.getCTRow().getOutlineLevel(), "blank row outline " + (r + 1));
                assertTrue(row.getCTRow().getHidden(), "blank row hidden " + (r + 1));
            }

            XSSFRow summary = sheet.getRow(ModelProdSalesLayout.rowWeekGroup() - 1);
            assertNotNull(summary);
            assertTrue(summary.getCTRow().isSetCollapsed() && summary.getCTRow().getCollapsed());
            assertFalse(summary.getCTRow().isSetHidden() && summary.getCTRow().getHidden());

            for (int r = ModelProdSalesLayout.rowHeader() - 1; r <= 40; r++) {
                XSSFRow row = sheet.getRow(r);
                assertNotNull(row);
                assertFalse(row.getZeroHeight(), "data/header row " + (r + 1));
                assertFalse(row.getCTRow().isSetHidden() && row.getCTRow().getHidden(),
                        "data/header row " + (r + 1) + " hidden");
                assertFalse(row.getCTRow().isSetOutlineLevel()
                                && row.getCTRow().getOutlineLevel() > 0,
                        "data/header row " + (r + 1) + " outline");
            }
        }
    }
}
