package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;

/**
 * 制程组头行（公式版）：对齐 VBA {@code FillPlanDataRowFormula}。
 */
public final class BottleneckProcGroupHeaderFormulaWriter {

    private BottleneckProcGroupHeaderFormulaWriter() {
    }

    public static void write(BottleneckIntegrateContext ctx, Sheet wsOut, String modelKey,
                              int targetRow, String planProc, int weekCnt, int planRow) {
        String modelLit = BottleneckExcelUtils.formulaLit(modelKey);
        String procLit = BottleneckExcelUtils.formulaLit(planProc);
        BottleneckOutputColumnMap cols = resolveOutCols(ctx);
        clearProcGroupMetaColumns(wsOut, targetRow, cols);
        BottleneckExcelUtils.setCellString(wsOut, targetRow - 1, cols.item() - 1, planProc);
        if (weekCnt < 1) {
            return;
        }
        int hdrRow = ctx.getSheetHeaderRow(ctx.getWsPlan());
        int last = BottleneckExcelUtils.lastColWithData(ctx.getWsPlan(), hdrRow - 1) + 1;
        int w = 0;
        for (int c = ctx.getPlanColWeekStart(); c <= last && w < weekCnt; c++) {
            if (BottleneckPlanWeekHdr.textAt(ctx.getWsPlan(), hdrRow, c).isEmpty()) {
                continue;
            }
            w++;
            int outCol = cols.weekStart() + w - 1;
            String formula = planRow > 0
                    ? BottleneckFormulaBuilder.planWeekCellRef(ctx, planRow, outCol)
                    : BottleneckFormulaBuilder.letPlanWeekLookup(ctx, ctx.getWsPlan(),
                            modelLit, procLit, outCol);
            BottleneckExcelUtils.setFormula(wsOut, targetRow - 1, outCol - 1, "=" + formula);
        }
    }

    /** 制程组头行仅保留 Q=制程名 + 周列公式，清空料号块元数据列避免残留公式/错误 */
    private static void clearProcGroupMetaColumns(Sheet wsOut, int targetRow, BottleneckOutputColumnMap cols) {
        int r = targetRow - 1;
        int weekStart = cols.weekStart();
        for (int c = BottleneckConstants.COL_SHARED; c < weekStart; c++) {
            if (c == cols.item()) {
                continue;
            }
            BottleneckExcelUtils.clearCell(wsOut, r, c - 1);
        }
    }

    private static BottleneckOutputColumnMap resolveOutCols(BottleneckIntegrateContext ctx) {
        BottleneckOutputColumnMap m = ctx.getOutCols();
        if (m == null) {
            m = BottleneckOutputColumnMap.resolve(ctx);
            ctx.setOutCols(m);
        }
        return m;
    }
}
