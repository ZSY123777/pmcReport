package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * 数值版须与 VBA CalcTailGapDaysValue 一致：读输出表 ord 行 + 天数行，不重算缺口。
 */
class BottleneckTailGapDaysCalcTest {

    @Test
    void computeReadsOrdRowLikeVba() throws Exception {
        BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
        ctx.setLayoutColLead(1);
        ctx.setColGapDays(BottleneckConstants.COL_TAIL_START);
        BottleneckOutputColumnMap cols = BottleneckOutputColumnMap.resolve(ctx);
        int mainR = 4;
        int ordR = mainR + BottleneckConstants.BLOCK_SIZE - 1;

        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("OUT");
            BottleneckExcelUtils.setCellString(sh, mainR - 1, cols.lt() - 1, "30");
            int s = BottleneckConstants.COL_WEEK_START;
            BottleneckExcelUtils.setCellNumeric(sh, BottleneckConstants.ROW_LT_DAYS - 1, s - 1, 50);
            BottleneckExcelUtils.setCellNumeric(sh, BottleneckConstants.ROW_LT_DAYS - 1, s, 100);
            BottleneckExcelUtils.setCellNumeric(sh, BottleneckConstants.ROW_LT_DAYS - 1, s + 1, 150);
            BottleneckExcelUtils.setCellNumeric(sh, ordR - 1, s - 1, 10);
            BottleneckExcelUtils.setCellNumeric(sh, ordR - 1, s, -5);
            BottleneckExcelUtils.setCellNumeric(sh, ordR - 1, s + 1, 20);

            double v = BottleneckTailGapDaysCalc.compute(ctx, sh, cols, mainR, ordR,
                    BottleneckConstants.COL_TAIL_START - 1, dummyMat());
            assertEquals(100 - 30, v, 0.001, "有负缺口取最小天数行-L/T");
        }
    }

    @Test
    void computeNoNegativeUsesMaxLtDays() throws Exception {
        BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
        ctx.setLayoutColLead(1);
        ctx.setColGapDays(BottleneckConstants.COL_TAIL_START);
        BottleneckOutputColumnMap cols = BottleneckOutputColumnMap.resolve(ctx);
        int mainR = 4;
        int ordR = mainR + BottleneckConstants.BLOCK_SIZE - 1;

        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("OUT");
            BottleneckExcelUtils.setCellString(sh, mainR - 1, cols.lt() - 1, "12");
            int s = BottleneckConstants.COL_WEEK_START;
            BottleneckExcelUtils.setCellNumeric(sh, BottleneckConstants.ROW_LT_DAYS - 1, s, 80);
            BottleneckExcelUtils.setCellNumeric(sh, BottleneckConstants.ROW_LT_DAYS - 1, s + 1, 200);
            BottleneckExcelUtils.setCellNumeric(sh, ordR - 1, s, 1);
            BottleneckExcelUtils.setCellNumeric(sh, ordR - 1, s + 1, 2);

            int periodEnd = BottleneckConstants.COL_TAIL_START - 1;
            assertFalse(BottleneckTailGapDaysCalc.hasNegativeOrdGap(sh, ordR, periodEnd));
            assertEquals(200, BottleneckTailGapDaysCalc.maxLtDays(sh, periodEnd), 0.001);

            double v = BottleneckTailGapDaysCalc.compute(ctx, sh, cols, mainR, ordR, periodEnd, dummyMat());
            assertEquals(200 - 12, v, 0.001);
        }
    }

    @Test
    void computeNoNegativeDoesNotReturnZeroWhenMaxDaysPositive() throws Exception {
        BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
        ctx.setLayoutColLead(1);
        ctx.setColGapDays(BottleneckConstants.COL_TAIL_START);
        BottleneckOutputColumnMap cols = BottleneckOutputColumnMap.resolve(ctx);
        int mainR = 4;
        int ordR = mainR + BottleneckConstants.BLOCK_SIZE - 1;

        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("OUT");
            BottleneckExcelUtils.setCellString(sh, mainR - 1, cols.lt() - 1, "0");
            int s = BottleneckConstants.COL_WEEK_START;
            BottleneckExcelUtils.setCellNumeric(sh, BottleneckConstants.ROW_LT_DAYS - 1, s + 2, 374);
            for (int c = s; c <= s + 2; c++) {
                BottleneckExcelUtils.setCellNumeric(sh, ordR - 1, c, 10);
            }

            double v = BottleneckTailGapDaysCalc.compute(ctx, sh, cols, mainR, ordR,
                    BottleneckConstants.COL_TAIL_START - 1, dummyMat());
            assertEquals(374, v, 0.001, "无负缺口时应为 MAX(天数行)-L/T，不得为 0");
        }
    }

    private static BottleneckMaterialItem dummyMat() {
        BottleneckMaterialItem m = new BottleneckMaterialItem();
        m.setPn("P1");
        return m;
    }
}
