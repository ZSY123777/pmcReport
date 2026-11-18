package com.pva.bottleneck;

import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnRulesDefinitionSheetTest {

    @Test
    void rulesSheetIsFirstWithTitle() throws Exception {
        ZipSecureFile.setMinInflateRatio(0.001);
        byte[] template = BnImportTemplateBuilder.build();
        try (SXSSFWorkbook wb = new SXSSFWorkbook(10)) {
            BnExportStyles styles = BnExportStyles.create(wb);
            wb.createSheet("t");
            BnRulesDefinitionSheet.appendAndMoveFirst(wb, styles);
            assertEquals(BnSheetNames.RULES_DEFINITION, wb.getSheetName(0));
            wb.dispose();
        }
        try (java.io.ByteArrayInputStream in = new java.io.ByteArrayInputStream(template);
             org.apache.poi.xssf.usermodel.XSSFWorkbook xssf = new org.apache.poi.xssf.usermodel.XSSFWorkbook(in)) {
            assertEquals(BnSheetNames.RULES_DEFINITION, xssf.getSheetName(0));
        }
    }
}