package com.pva.bottleneck;

import com.pva.excel.PvaExcelBytes;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** 用户导出的瓶颈明细（手工拆 1 月）表头须无 1月-27、含四周。 */
class BnUserExportProdPlanInspectTest {

    private static final Path USER_EXPORT = Path.of("target", "user-export-test.xlsx");

    @Test
    void prodPlanHeaders_janSplit_noMonthColumn() throws Exception {
        assumeTrue(Files.isRegularFile(USER_EXPORT), "missing " + USER_EXPORT);
        byte[] bytes = PvaExcelBytes.loadExcelBytes(USER_EXPORT);
        try (Workbook wb = WorkbookFactory.create(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheet(BnSheetNames.PROD_PLAN);
            assumeTrue(sheet != null, "no prod plan sheet");
            int headerRow0 = findHeaderRow(sheet);
            Row header = sheet.getRow(headerRow0);
            FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
            List<String> labels = readPeriodLabels(header, ev);
            LocalDate jan2027 = LocalDate.of(2027, 1, 1);
            for (String label : labels) {
                LocalDate m = BnPeriodUtil.parseStoredMonthLabel(label);
                assertFalse(jan2027.equals(m), "header still has Jan month column: " + label);
            }
            List<String> janWeeks = BnMonthWeekSplitter.weekLabelsForMonth("1月-27");
            for (String week : janWeeks) {
                boolean found = labels.stream().anyMatch(l -> BnPeriodUtil.rangeLabelsMatch(l, week));
                assertTrue(found, "missing week header: " + week + " in " + labels);
            }
        }
    }

    private static List<String> readPeriodLabels(Row header, FormulaEvaluator ev) {
        List<String> labels = new ArrayList<>();
        for (int c = BnSheetLayout.ProdPlan.FIRST_PERIOD_COL - 1; c < 120; c++) {
            Cell cell = header.getCell(c);
            String label = BnPeriodUtil.importPeriodHeaderLabel(cell);
            if (label.isEmpty() && cell != null) {
                label = BnPeriodUtil.importRangeLabel(
                        com.pva.excel.CellValues.rawCellText(cell).trim());
            }
            if (!label.isEmpty()) {
                labels.add(label);
            }
        }
        return labels;
    }

    private static int findHeaderRow(Sheet sheet) {
        for (int r = 0; r < 10; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = 0; c < 20; c++) {
                Cell cell = row.getCell(c);
                if (cell == null) {
                    continue;
                }
                String t = com.pva.excel.CellValues.rawCellText(cell);
                if (t != null && t.contains("制程")) {
                    return r;
                }
            }
        }
        return BnSheetLayout.ProdPlan.HEADER_ROW - 1;
    }
}
