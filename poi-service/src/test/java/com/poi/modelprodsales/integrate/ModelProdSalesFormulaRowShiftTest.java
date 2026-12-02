package com.poi.modelprodsales.integrate;

import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

class ModelProdSalesFormulaRowShiftTest {

    @Test
    void shiftDeleted_movesRowsAndShrinksAreaWithoutParsingLet() {
        int[] neu = new int[] {0, -1, -1, 1, 2};
        String let = ModelProdSalesFormulaRowShift.shiftDeleted(
                "_xlfn.LET(_xlpm.a,'1000'!A5,_xlpm.a10,1)", "集团汇总", "1000", neu, 2);
        assertEquals("_xlfn.LET(_xlpm.a,'1000'!A3,_xlpm.a10,1)", let);
        assertEquals("SUM('1000'!A2:A3)", ModelProdSalesFormulaRowShift.shiftDeleted(
                "SUM('1000'!A2:A5)", "集团汇总", "1000", neu, 2));
        assertEquals("A5", ModelProdSalesFormulaRowShift.shiftDeleted(
                "A5", "集团汇总", "1000", neu, 2));
        assertEquals("\"A5\"", ModelProdSalesFormulaRowShift.shiftDeleted(
                "\"A5\"", "1000", "1000", neu, 2));
    }

    /** 删分厂行时，跨表 项目!A51 不得被误拆成 项目!#REF!（识别到但不改写时必须整段跳过）。 */
    @Test
    void shiftDeleted_skipsUnchangedCrossSheetRefs() {
        int[] neu = new int[80];
        int w = 0;
        for (int i = 0; i < 80; i++) {
            if (i >= 50 && i <= 59) {
                neu[i] = -1;
            } else {
                neu[i] = w++;
            }
        }
        assertEquals("项目!A51", ModelProdSalesFormulaRowShift.shiftDeleted(
                "项目!A51", "1000", "1000", neu, 10));
        assertEquals("'项目'!A51+B2", ModelProdSalesFormulaRowShift.shiftDeleted(
                "'项目'!A51+B2", "1000", "1000", neu, 10));
        assertEquals("项目!#REF!", ModelProdSalesFormulaRowShift.shiftDeleted(
                "项目!A51", "1000", "项目", neu, 10));
        assertEquals("#REF!", ModelProdSalesFormulaRowShift.shiftDeleted(
                "A51", "1000", "1000", neu, 10));
    }

    @Test
    void reconcile_keepsFreshWorkbookInsteadOfRewritingTheOldOne() throws Exception {
        byte[] previous = new byte[] {1, 2, 3};
        byte[] fresh = new byte[] {4, 5, 6};
        assertSame(fresh, ModelProdSalesOutputReconcileSupport.reconcile(previous, fresh));
        assertArrayEquals(new byte[] {4, 5, 6}, fresh);
        assertSame(fresh, ModelProdSalesOutputReconcileSupport.reconcile(null, fresh));
    }

    @Test
    void shiftCopied_movesRelativeRowsOnly() {
        assertEquals("A15+$A$10", ModelProdSalesFormulaRowShift.shiftCopied(
                "A10+$A$10", "1000", "1000", 9, 12, 5));
    }

    @Test
    void deleteRanges_rewritesFormulaAndMovesRow() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            XSSFSheet plant = wb.createSheet("1000");
            XSSFSheet group = wb.createSheet("集团汇总");
            for (int r = 0; r < 5; r++) {
                plant.createRow(r).createCell(0).setCellValue("r" + r);
            }
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                    group.createRow(0).createCell(0),
                    "_xlfn.LET(_xlpm.a,'1000'!A5,1)");
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(
                    plant.getRow(4).createCell(1), "A5+1");
            ModelProdSalesSheetRowDelete.deleteRanges(wb, plant, Collections.singletonList(new int[] {1, 2}));
            assertEquals("_xlfn.LET(_xlpm.a,'1000'!A3,1)",
                    ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(group.getRow(0).getCell(0)));
            assertEquals("A3+1",
                    ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(plant.getRow(2).getCell(1)));
            assertEquals("r4", plant.getRow(2).getCell(0).getStringCellValue());
        }
    }
}
