package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 数据清洗后第 1 行：无 {@code t="s"}、周期区数字不得当共享字符串下标误 carry。
 */
class DemandSummaryCleanedGroupRowTest {

    @Test
    void syntheticMisindexedCellsDoNotPoisonCarry() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet(DemandSummaryLayout.UPLOAD_SHEET_RD_BOM);
            Row g = sheet.createRow(0);
            int first = 22;
            g.createCell(first - 1).setCellValue("《光学投产-DP");
            g.createCell(first + 3).setCellValue(1.0);
            g.createCell(first + 10).setCellValue("《瓶颈物料");

            Row h = sheet.createRow(DemandSummaryLayout.HEADER_ROW - 1);
            h.createCell(10).setCellValue("BOM料号");
            h.createCell(20).setCellValue("需求用量");
            h.createCell(first - 1).setCellValue("12/8`12/14");
            h.createCell(first).setCellValue("12/15`12/21");
            h.createCell(first + 10).setCellValue("1/1`1/7");

            FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
            Set<String> groups = DemandSummaryImporter.periodGroupsForTest(sheet, ev);
            assertTrue(groups.contains(BnDemandSummaryValues.GROUP_OPTICAL_DP));
            assertTrue(groups.contains(BnDemandSummaryValues.GROUP_BN_ALLOC));
        }
    }
}