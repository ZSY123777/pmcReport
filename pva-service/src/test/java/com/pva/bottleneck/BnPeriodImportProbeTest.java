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

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class BnPeriodImportProbeTest {

    private static final Path USER_BOTTLENECK_EXPORT =
            Path.of("C:/Users/eva.zhan/Downloads/瓶颈汇总20261019093231.xlsx");

    /** 回归：18MB 磁盘体积但「瓶颈汇总明细」sheet 解压约 117MB，须能打开再导入。 */
    @Test
    void openUserBottleneckExport20261019093231() throws Exception {
        assumeTrue(java.nio.file.Files.isRegularFile(USER_BOTTLENECK_EXPORT), "missing export xlsx");
        try (InputStream in = PvaExcelBytes.openExcelStream(USER_BOTTLENECK_EXPORT);
             Workbook wb = WorkbookFactory.create(in)) {
            Sheet prodPlan = wb.getSheet(BnSheetNames.PROD_PLAN);
            assertNotNull(prodPlan);
            assertNotNull(wb.getSheet(BnOutLayout.SUMMARY_SHEET));
            System.out.println("sheets=" + wb.getNumberOfSheets()
                    + " prodPlanLastRow=" + prodPlan.getLastRowNum());
        }
    }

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
