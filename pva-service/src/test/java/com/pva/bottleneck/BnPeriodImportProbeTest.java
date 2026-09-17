package com.pva.bottleneck;

import com.pva.excel.CellValues;
import com.pva.excel.PvaExcelBytes;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assumptions.assumeTrue;

class BnPeriodImportProbeTest {

    @Test
    void probeStandardWorkbookMonthHeaders() throws Exception {
        Path path = Path.of("C:/Users/eva.zhan/Downloads/20260906 瓶颈表 新~.xlsx");
        assumeTrue(java.nio.file.Files.isRegularFile(path), "standard workbook missing");
        try (InputStream in = PvaExcelBytes.openExcelStream(path);
             Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = wb.getSheet("到料计划");
            Row header = sheet.getRow(0);
            for (int c = 14; c <= 18; c++) {
                String importLabel = BnPeriodUtil.importLabel(header.getCell(c - 1));
                String display = CellValues.displayCellText(header.getCell(c - 1));
                String parsed = String.valueOf(BnPeriodUtil.parseStoredMonthLabel(importLabel));
                System.out.println("col=" + c + " display=" + display + " import=" + importLabel + " reparse=" + parsed);
            }
        }
    }
}
