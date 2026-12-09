package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.SheetConditionalFormatting;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.time.YearMonth;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesPlantBottleneckDpConditionalFormatSupportTest {

    @Test
    void applySheet_writesRuleWithoutTolerance_onNearWeeks() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet sheet = wb.createSheet("1000");
            ModelProdSalesStyles styles = new ModelProdSalesStyles(wb);
            ModelProdSalesColumnMap cols = ModelProdSalesLayout.columnMap(java.util.List.of(2026));
            ModelProdSalesLayout.setPeriodAnchor(YearMonth.of(2026, 6));
            try {
                ModelProdSalesSheetBuilder.writeHeaders(sheet, java.util.List.of(2026), cols, styles);
                int dataStart = ModelProdSalesLayout.rowDataStart() - 1;
                for (int i = 0; i < ModelProdSalesLayout.ROWS_PER_BLOCK; i++) {
                    org.apache.poi.ss.usermodel.Row row = sheet.createRow(dataStart + i);
                    row.createCell(ModelProdSalesLayout.COL_ITEM)
                            .setCellValue(ModelProdSalesLayout.ITEM_LABELS[i]);
                }
                int before = sheet.getSheetConditionalFormatting().getNumConditionalFormattings();
                int added = ModelProdSalesPlantBottleneckDpConditionalFormatSupport
                        .applySheet(sheet, YearMonth.of(2026, 6));
                assertEquals(1, added);
                SheetConditionalFormatting cf = sheet.getSheetConditionalFormatting();
                assertEquals(before + 1, cf.getNumConditionalFormattings());
                String formula = cf.getConditionalFormattingAt(before).getRule(0).getFormula1();
                assertTrue(formula.contains("投产计划-DP"), formula);
                assertTrue(formula.contains("瓶颈投产-物料"), formula);
                assertTrue(formula.contains("N("), formula);
                assertTrue(formula.contains(">"), formula);
                assertTrue(!formula.contains("0.51"), "新条件格式无 0.51 容差: " + formula);
                CellRangeAddress[] ranges = cf.getConditionalFormattingAt(before).getFormattingRanges();
                assertTrue(ranges.length >= 1);
            } finally {
                ModelProdSalesLayout.clearPeriodAnchor();
            }
        }
    }
}
