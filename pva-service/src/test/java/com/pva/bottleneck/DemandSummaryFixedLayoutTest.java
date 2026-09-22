package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;

import java.io.FileInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class DemandSummaryFixedLayoutTest {

    @Test
    void parsesHeadersWithAltGroupLargePriorityColumn() throws Exception {
        Path file = Paths.get("D:\\h\\RD  SMT总需求模版 9.11(1).xlsm");
        assumeTrue(Files.isRegularFile(file), "template not found");
        try (Workbook wb = WorkbookFactory.create(new FileInputStream(file.toFile()))) {
            Sheet sheet = wb.getSheet("需求汇总");
            assumeTrue(sheet != null);
            Row header = sheet.getRow(DemandSummaryLayout.HEADER_ROW - 1);
            DemandSummaryFixedLayout layout = DemandSummaryFixedLayout.parse(header, null);
            assertEquals(24, layout.colAltGroupLargePriority);
            assertEquals(25, layout.colAltGroupLarge);
            assertEquals(26, layout.colDemandUsage);
            assertEquals(27, layout.firstPeriodCol);
        }
    }

    @Test
    void parsesHeadersWithoutAltGroupLargePriorityColumn() throws Exception {
        Path file = Paths.get("D:\\h\\RD  SMT总需求模版 9.11.xlsm");
        assumeTrue(Files.isRegularFile(file), "template not found");
        try (Workbook wb = WorkbookFactory.create(new FileInputStream(file.toFile()))) {
            Sheet sheet = wb.getSheet("需求汇总");
            assumeTrue(sheet != null);
            Row header = sheet.getRow(DemandSummaryLayout.HEADER_ROW - 1);
            DemandSummaryFixedLayout layout = DemandSummaryFixedLayout.parse(header, null);
            assertEquals(0, layout.colAltGroupLargePriority);
            assertEquals(24, layout.colAltGroupLarge);
            assertEquals(25, layout.colDemandUsage);
            assertEquals(26, layout.firstPeriodCol);
        }
    }
}
