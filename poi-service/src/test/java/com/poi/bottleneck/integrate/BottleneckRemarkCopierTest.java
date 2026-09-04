package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BottleneckRemarkCopierTest {

    private static final String LONG_A =
            "VERY-LONG-PREFIX-AAA-12.8T XPO 8DR8 TRO, Sipho, Ara T, 666";
    private static final String LONG_B =
            "VERY-LONG-PREFIX-BBB-12.8T XPO 8DR8 TRO, Sipho, Ara T, 666";

    @Test
    void sanitizeSheetName_truncatesToSameTail_forDifferentModels() {
        String a = BottleneckExcelUtils.sanitizeSheetName(LONG_A);
        String b = BottleneckExcelUtils.sanitizeSheetName(LONG_B);
        assertEquals(a, b, "不同长机种可截成同一 Sheet 名，故不能靠表名比对");
        assertTrue(a.length() <= BottleneckConstants.OUTPUT_SHEET_MODEL_TAIL_LEN);
    }

    @Test
    void findPrior_matchesByStampedFullModelKey_notSheetName() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet priorA = createOutputSheet(wb, "tail-shared", LONG_A);
            writeRemark(priorA, "100-0021", "备注A");

            Sheet priorB = createOutputSheet(wb, "tail-shared（2）", LONG_B);
            writeRemark(priorB, "100-0021", "备注B");

            Sheet neu = wb.createSheet("tail-shared（3）");

            Sheet foundA = BottleneckRemarkCopier.findPriorOutputSheet(wb, LONG_A, neu.getSheetName());
            Sheet foundB = BottleneckRemarkCopier.findPriorOutputSheet(wb, LONG_B, neu.getSheetName());

            assertNotNull(foundA);
            assertNotNull(foundB);
            assertEquals(priorA.getSheetName(), foundA.getSheetName());
            assertEquals(priorB.getSheetName(), foundB.getSheetName());
        }
    }

    @Test
    void copyRemarks_usesStampedModelKey() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            BottleneckIntegrateContext ctx = bareCtx(wb);
            Sheet prior = createOutputSheet(wb, "old", LONG_A);
            writeRemark(prior, "100-0021", "保留备注");

            Sheet neu = createOutputSheet(wb, "new", LONG_A);
            writePnOnly(neu, "100-0021");

            int n = BottleneckRemarkCopier.copyRemarksFromPriorSheet(ctx, LONG_A, neu, null);
            assertEquals(1, n);
            assertEquals("保留备注", BottleneckExcelUtils.cellString(neu,
                    BottleneckConstants.OUT_ROW_DATA_START - 1,
                    BottleneckConstants.COL_REMARK - 1));
        }
    }

    @Test
    void findPrior_legacyFallback_readsItemColumnFullModel() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet prior = wb.createSheet("截断名");
            // 仅标记，无 DY1 完整机种（模拟旧文件）
            BottleneckExcelUtils.setCellString(prior, 0, BottleneckConstants.COL_OUTPUT_MAX - 1,
                    BottleneckConstants.OUTPUT_SHEET_MARKER);
            BottleneckExcelUtils.setCellString(prior, BottleneckConstants.OUT_ROW_DATA_START - 1,
                    BottleneckConstants.COL_ITEM - 1, "PCBA");
            BottleneckExcelUtils.setCellString(prior, BottleneckConstants.OUT_ROW_DATA_START,
                    BottleneckConstants.COL_ITEM - 1, LONG_A);
            BottleneckExcelUtils.setCellString(prior, BottleneckConstants.OUT_ROW_DATA_START,
                    BottleneckConstants.COL_PN - 1, "100-0021");
            BottleneckExcelUtils.setCellString(prior, BottleneckConstants.OUT_ROW_DATA_START,
                    BottleneckConstants.COL_REMARK - 1, "旧备注");

            Sheet found = BottleneckRemarkCopier.findPriorOutputSheet(wb, LONG_A, "new");
            assertNotNull(found);
            assertEquals("截断名", found.getSheetName());

            assertNull(BottleneckRemarkCopier.findPriorOutputSheet(wb, LONG_B, "new"),
                    "另一长机种不应命中仅靠表名撞尾的旧表");
        }
    }

    @Test
    void copyRemarks_writesValueNotFormula() throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            BottleneckIntegrateContext ctx = bareCtx(wb);
            Sheet prior = createOutputSheet(wb, "old", LONG_A);
            int r = BottleneckConstants.OUT_ROW_DATA_START - 1;
            BottleneckExcelUtils.setCellString(prior, r, BottleneckConstants.COL_PN - 1, "100-0021");
            org.apache.poi.ss.usermodel.Row row = prior.getRow(r);
            if (row == null) {
                row = prior.createRow(r);
            }
            org.apache.poi.ss.usermodel.Cell formulaCell = row.createCell(BottleneckConstants.COL_REMARK - 1);
            formulaCell.setCellFormula("\"备注来自公式\"");
            wb.getCreationHelper().createFormulaEvaluator().evaluateFormulaCell(formulaCell);

            Sheet neu = createOutputSheet(wb, "new", LONG_A);
            writePnOnly(neu, "100-0021");

            int n = BottleneckRemarkCopier.copyRemarksFromPriorSheet(ctx, LONG_A, neu, null);
            assertEquals(1, n);
            org.apache.poi.ss.usermodel.Cell dest = neu.getRow(r).getCell(BottleneckConstants.COL_REMARK - 1);
            assertNotNull(dest);
            assertTrue(dest.getCellType() != org.apache.poi.ss.usermodel.CellType.FORMULA,
                    "备注目标格不应是公式");
            assertEquals("备注来自公式", BottleneckExcelUtils.cellString(neu, r, BottleneckConstants.COL_REMARK - 1));
        }
    }

    private static BottleneckIntegrateContext bareCtx(XSSFWorkbook wb) {
        BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
        ctx.setWorkbook(wb);
        ctx.setLayoutColLead(1);
        ctx.setOutCols(BottleneckOutputColumnMap.resolve(ctx));
        return ctx;
    }

    private static Sheet createOutputSheet(XSSFWorkbook wb, String sheetName, String fullModel) {
        Sheet sh = wb.createSheet(sheetName);
        BottleneckExcelUtils.setCellString(sh, 0, BottleneckConstants.OUTPUT_SHEET_MODEL_KEY_COL - 1, fullModel);
        BottleneckExcelUtils.setCellString(sh, 0, BottleneckConstants.COL_OUTPUT_MAX - 1,
                BottleneckConstants.OUTPUT_SHEET_MARKER);
        return sh;
    }

    private static void writeRemark(Sheet sh, String pn, String remark) {
        int r = BottleneckConstants.OUT_ROW_DATA_START - 1;
        BottleneckExcelUtils.setCellString(sh, r, BottleneckConstants.COL_PN - 1, pn);
        BottleneckExcelUtils.setCellString(sh, r, BottleneckConstants.COL_REMARK - 1, remark);
        BottleneckExcelUtils.setCellString(sh, r, BottleneckConstants.COL_ITEM - 1, "x");
    }

    private static void writePnOnly(Sheet sh, String pn) {
        int r = BottleneckConstants.OUT_ROW_DATA_START - 1;
        BottleneckExcelUtils.setCellString(sh, r, BottleneckConstants.COL_PN - 1, pn);
    }
}
