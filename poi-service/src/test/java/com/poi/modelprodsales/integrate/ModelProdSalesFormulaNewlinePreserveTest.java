package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 中文 LET 落盘：必须 _xlfn.LET + _xlpm.变量，且不得残留 @。
 */
class ModelProdSalesFormulaNewlinePreserveTest {

    @Test
    void remainingLet_noNote_pairPerLine() {
        String f = ModelProdSalesExcelFormula.safeDpPlanWeekRemaining(
                "项目!CI29", "0.5", "项目!CG31", "项目!CH32", null);
        assertTrue(f.startsWith("LET("), f);
        assertFalse(f.contains("说明"), f);
        assertTrue(f.contains("项目!CI29"), f);
        assertTrue(f.contains("项目!CI29=\"-\""), f);
        assertTrue(f.contains("剩余销, 销*(1-跨总和),"), f);
        assertTrue(f.contains("ROUND(剩余销/(光良*模良),0)"), f);
    }

    @Test
    void writeRoundTrip_moduleInput_hasXlpmNoAt() throws Exception {
        String left = ModelProdSalesExcelFormula.safeMultiplyByYield("(项目!BH16)", "项目!BH17");
        String f = ModelProdSalesExcelFormula.safeMultiplyCoercingDash(left, "项目!BH25");
        assertFalse(f.contains("说明"), f);
        assertFalse(f.contains("(LET("), f);

        String back = writeAndReload(f);
        assertTrue(back.toUpperCase().contains("LET("), back);
        assertTrue(back.contains("_xlfn.LET") || back.contains("_xlpm."), back);
        assertTrue(back.contains("_xlpm.数量") || back.contains("_xlpm.半成品"), back);
        assertTrue(back.contains("_xlpm.良率") || back.contains("_xlpm.厂别比例"), back);
        assertFalse(back.contains("@"), "落盘不得残留 @: " + back);
        assertFalse(back.contains("剩余_xlpm."), back);
    }

    @Test
    void writeRoundTrip_dpSum_hasXlpmNoAt() throws Exception {
        String a = ModelProdSalesExcelFormula.safeDpPlanWeekRemaining(
                "项目!CU29",
                "MAX(0,1-0)",
                "项目!CS31",
                "项目!CT32",
                null);
        String b = ModelProdSalesExcelFormula.safeDpPlanWeekRemaining(
                "项目!CY29",
                "MAX(0,1-0)",
                "项目!CS31",
                "项目!CX32",
                null);
        String sum = ModelProdSalesExcelFormula.sumTwoExprs(a, b);
        assertFalse(sum.contains("说明"), sum);

        String back = writeAndReload(sum);
        assertTrue(back.contains("_xlpm.跨段") || back.contains("_xlpm.不跨段"), back);
        assertTrue(back.contains("_xlpm.销") || back.contains("_xlpm.剩余销"), back);
        assertFalse(back.contains("@"), "落盘不得残留 @: " + back);
        assertFalse(back.contains("剩余_xlpm.销"), back);
        assertFalse(back.contains("不_xlpm.跨段"), back);
    }

    private static String writeAndReload(String formula) throws Exception {
        byte[] bytes;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("t");
            Cell cell = sheet.createRow(0).createCell(0);
            ModelProdSalesExcelFormula.setCellFormulaPreservingNewlines(cell, formula);
            assertEquals(CellType.FORMULA, cell.getCellType());
            String stored = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(cell);
            assertTrue(stored != null && !stored.isBlank(), "写入后应有公式");
            assertFalse(stored.contains("@"), "写入瞬间不得含 @: " + stored);
            wb.write(bos);
            bytes = bos.toByteArray();
        }
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Cell cell = wb.getSheetAt(0).getRow(0).getCell(0);
            String back = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(cell);
            assertTrue(back != null && !back.isBlank(), "重载后应有公式");
            return back;
        }
    }
}
