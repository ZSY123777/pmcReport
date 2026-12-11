package com.pva.bottleneck;

import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BnRulesDefinitionSheetTest {

    @Test
    void rulesSheetIsFirstOnDownloadTemplate() throws Exception {
        byte[] template = BnImportTemplateBuilder.build();
        try (java.io.ByteArrayInputStream in = new java.io.ByteArrayInputStream(template);
             org.apache.poi.xssf.usermodel.XSSFWorkbook wb =
                     new org.apache.poi.xssf.usermodel.XSSFWorkbook(in)) {
            assertEquals(BnSheetNames.RULES_DEFINITION, wb.getSheetName(0));
        }
    }
}