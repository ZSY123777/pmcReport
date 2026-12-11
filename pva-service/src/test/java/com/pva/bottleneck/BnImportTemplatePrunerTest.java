package com.pva.bottleneck;

import org.apache.poi.openxml4j.util.ZipSecureFile;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnImportTemplatePrunerTest {

    @Test
    void uploadTemplateHasRulesSheetAndNineSources() throws Exception {
        ZipSecureFile.setMinInflateRatio(0.001);
        byte[] template = BnImportTemplateBuilder.build();
        try (ByteArrayInputStream in = new ByteArrayInputStream(template);
             XSSFWorkbook wb = new XSSFWorkbook(in)) {
            assertEquals(BnSheetNames.RULES_DEFINITION, wb.getSheetName(0));
            assertEquals(BnSheetNames.rawSheets().size() + 1, wb.getNumberOfSheets());
            for (int i = 1; i < wb.getNumberOfSheets(); i++) {
                assertTrue(BnSheetNames.rawSheets().contains(wb.getSheetName(i)));
            }
            assertNull(wb.getSheet("瓶颈汇总"));
            assertNull(wb.getSheet("需求汇总"));
        }
    }

}