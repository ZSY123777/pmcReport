package com.pva.proddemand;

import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class PpYieldImportTest {

    @Test
    void formulaCellUsesEvaluatedOrCachedValue() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Row row = wb.createSheet().createRow(0);
            row.createCell(0).setCellFormula("0.85*1");
            FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
            ev.evaluateAll();
            PpProdDemandImporter importer = new PpProdDemandImporter(null);
            BigDecimal y = importer.yieldDecimalPublic(row, 0, ev);
            assertNotNull(y);
            assertEquals(0, new BigDecimal("0.85").compareTo(y));
        }
    }

    @Test
    void percentTextNormalizesToFraction() {
        PpProdDemandImporter importer = new PpProdDemandImporter(null);
        Row row = new XSSFWorkbook().createSheet().createRow(0);
        row.createCell(0).setCellValue("92%");
        assertEquals(0, new BigDecimal("0.92").compareTo(importer.yieldDecimalPublic(row, 0, null)));
    }
}
