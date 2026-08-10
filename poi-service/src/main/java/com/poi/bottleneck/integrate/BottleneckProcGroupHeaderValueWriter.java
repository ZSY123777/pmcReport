package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;

/**
 * 制程组头行（数值版）：对齐 VBA {@code FillPlanDataRowValue}。
 */
public final class BottleneckProcGroupHeaderValueWriter {

    private BottleneckProcGroupHeaderValueWriter() {
    }

    public static void write(BottleneckIntegrateContext ctx, Sheet wsOut, int targetRow,
                              String planProc, int weekCnt, int planRow) {
        write(ctx, wsOut, targetRow, planProc, weekCnt, planRow, false);
    }

    public static void write(BottleneckIntegrateContext ctx, Sheet wsOut, int targetRow,
                              String planProc, int weekCnt, int planRow, boolean preserveFormula) {
        BottleneckOutputColumnMap cols = resolveOutCols(ctx);
        BottleneckExcelUtils.setCellString(wsOut, targetRow - 1, cols.item() - 1, planProc, preserveFormula);
        if (weekCnt < 1) {
            return;
        }
        Sheet wsPlan = ctx.getWsPlan();
        if (planRow < 1 || wsPlan == null) {
            cacheWeekColumns(ctx, wsOut, targetRow, weekCnt, cols, preserveFormula, null, -1);
            return;
        }
        cacheWeekColumns(ctx, wsOut, targetRow, weekCnt, cols, preserveFormula, wsPlan, planRow);
    }

    private static void cacheWeekColumns(BottleneckIntegrateContext ctx, Sheet wsOut, int targetRow,
                                          int weekCnt, BottleneckOutputColumnMap cols,
                                          boolean preserveFormula, Sheet wsPlan, int planRow) {
        int hdrRow = wsPlan == null ? 0 : ctx.getSheetHeaderRow(wsPlan);
        int last = wsPlan == null ? 0
                : BottleneckExcelUtils.lastColWithData(wsPlan, hdrRow - 1) + 1;
        int w = 0;
        for (int c = wsPlan == null ? 0 : ctx.getPlanColWeekStart(); c <= last && w < weekCnt; c++) {
            if (wsPlan != null && BottleneckPlanWeekHdr.textAt(wsPlan, hdrRow, c).isEmpty()) {
                continue;
            }
            w++;
            int outCol = cols.weekStart() + w - 1;
            if (wsPlan == null || planRow < 1) {
                BottleneckExcelUtils.setCellNumeric(wsOut, targetRow - 1, outCol - 1, 0, preserveFormula);
                continue;
            }
            org.apache.poi.ss.usermodel.Row planDataRow = wsPlan.getRow(planRow - 1);
            org.apache.poi.ss.usermodel.Cell planCell = planDataRow == null ? null : planDataRow.getCell(c - 1);
            if (planCell == null) {
                BottleneckExcelUtils.setCellNumeric(wsOut, targetRow - 1, outCol - 1, 0, preserveFormula);
                continue;
            }
            org.apache.poi.ss.usermodel.CellType t = planCell.getCellType();
            if (t == org.apache.poi.ss.usermodel.CellType.FORMULA) {
                t = planCell.getCachedFormulaResultType();
            }
            if (t == org.apache.poi.ss.usermodel.CellType.NUMERIC) {
                BottleneckExcelUtils.setCellNumeric(wsOut, targetRow - 1, outCol - 1,
                        BottleneckExcelUtils.cellDouble(wsPlan, planRow - 1, c - 1), preserveFormula);
            } else {
                BottleneckExcelUtils.setCellString(wsOut, targetRow - 1, outCol - 1,
                        BottleneckExcelUtils.cellString(wsPlan, planRow - 1, c - 1), preserveFormula);
            }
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
