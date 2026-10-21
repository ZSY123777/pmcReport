package com.pva.bottleneck;

import com.pva.excel.PvaExcelBytes;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class BnProdPlanImportLayoutTest {

    private static final Path USER_EXPORT =
            Path.of("C:/Users/eva.zhan/Downloads/瓶颈汇总20261019093231.xlsx");

    @Test
    void fromHeader_userExport_matchesTitleRow() throws Exception {
        assumeTrue(java.nio.file.Files.isRegularFile(USER_EXPORT), "missing export xlsx");
        try (InputStream in = PvaExcelBytes.openExcelStream(USER_EXPORT);
             Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = wb.getSheet(BnSheetNames.PROD_PLAN);
            assumeTrue(sheet != null, "no prod plan sheet");
            Row header = findProdPlanHeader(sheet);
            assumeTrue(header != null, "prod plan header row not found");
            FormulaEvaluator ev = wb.getCreationHelper().createFormulaEvaluator();
            BnProdPlanImportLayout.ColumnMap cols = BnProdPlanImportLayout.fromHeader(header, ev);
            assertEquals(2, cols.projectAuxCol());
            assertEquals(3, cols.remarkCol());
            assertEquals(4, cols.sheetTitleCol());
            assertEquals(5, cols.factoryCol());
            assertEquals(6, cols.modelCol());
            assertEquals(7, cols.processCol());
            assertEquals(8, cols.firstPeriodCol());
            String firstLabel = BnProdPlanImportLayout.periodHeaderLabel(header, cols.firstPeriodCol(), ev);
            assertFalse(firstLabel.isEmpty());
            assertEquals("10/15`10/21", firstLabel);
        }
    }

    private static Row findProdPlanHeader(Sheet sheet) {
        for (int r = 0; r < 10; r++) {
            Row row = sheet.getRow(r);
            if (row != null && BnProdPlanImportLayout.fromHeader(row, null).processCol() == 7) {
                return row;
            }
        }
        return null;
    }
}
