package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BnFilterableMergeTest {

    @BeforeEach
    void openSession() {
        BnExportSession.open();
    }

    @AfterEach
    void closeSession() {
        BnExportSession.close();
    }

    @Test
    void repeatColumnsDoesNotDuplicateRegisteredFormulas() throws Exception {
        try (SXSSFWorkbook wb = new SXSSFWorkbook(100)) {
            Sheet sheet = wb.createSheet("M1");
            BnExportStyles styles = BnExportStyles.create(wb);
            int blockFirst = 10;
            BnExportCells.formula(sheet, blockFirst, 5, "SUM(A1:A2)", styles.dengxianData);
            assertEquals(1, BnExportSession.registry().totalCount());

            BnFilterableMerge.repeatColumns(sheet, blockFirst, blockFirst + 4, 5, 5);

            assertEquals(1, BnExportSession.registry().totalCount(),
                    "merged filter copy must not re-register formulas for zip inject");
        }
    }
}
