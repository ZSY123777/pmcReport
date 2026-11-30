package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 数值版 Phase-2：在输出表块内按宏 {@code ApplyBlockValues} / {@code WriteBlockTailValues} 写死数值。
 * 前提：源表已由 {@link BottleneckSourceDataLoader} 预读；块内库存等元数据已落盘。
 */
@Component
public class BottleneckValueBlockApplier {

    /**
     * 对齐 VBA {@code ApplyBlockValues}：用输出表上已有的计划行/主量/到料/库存列算周列与缺口行。
     */
    public void applyBlockValues(BottleneckIntegrateContext ctx, Sheet wsOut, int baseRow, int weekCnt,
                                  int planDataRow, String factory) {
        applyBlockValues(ctx, wsOut, baseRow, weekCnt, planDataRow, factory, false);
    }

    public void applyBlockValues(BottleneckIntegrateContext ctx, Sheet wsOut, int baseRow, int weekCnt,
                                  int planDataRow, String factory, boolean preserveFormula) {
        applyBlockValues(ctx, wsOut, baseRow, weekCnt, planDataRow, factory, null, preserveFormula);
    }

    public void applyBlockValues(BottleneckIntegrateContext ctx, Sheet wsOut, int baseRow, int weekCnt,
                                  int planDataRow, String factory, BottleneckMaterialItem mat,
                                  boolean preserveFormula) {
        if (weekCnt < 1) {
            return;
        }
        BottleneckOutputColumnMap cols = ctx.getOutCols() != null
                ? ctx.getOutCols() : BottleneckOutputColumnMap.resolve(ctx);
        int mainR = baseRow;
        int otherR = baseRow + 1;
        int arrR = baseRow + 2;
        int prodR = baseRow + 3;
        int ordR = baseRow + BottleneckConstants.BLOCK_SIZE - 1;

        int weekStart = cols.weekStart();
        double qty = resolveBlockQty(wsOut, mainR, cols, mat)
                * blockOverFactorFromSheet(wsOut, mainR);
        for (int w = 1; w <= weekCnt; w++) {
            int col = weekStart + w - 1;
            double planQty = BottleneckExcelUtils.cellDouble(wsOut, planDataRow - 1, col - 1);
            BottleneckExcelUtils.setCellNumeric(wsOut, mainR - 1, col - 1, planQty * qty, preserveFormula);
        }

        GapStockSums stk = calcGapStockSumsFromBlock(wsOut, mainR, ordR, factory, cols);

        for (int w = 1; w <= weekCnt; w++) {
            int col = weekStart + w - 1;
            double sumDem = 0;
            double sumArr = 0;
            for (int c = weekStart; c <= col; c++) {
                sumDem += BottleneckExcelUtils.cellDouble(wsOut, mainR - 1, c - 1)
                        + BottleneckExcelUtils.cellDouble(wsOut, otherR - 1, c - 1);
                sumArr += BottleneckExcelUtils.cellDouble(wsOut, arrR - 1, c - 1);
            }
            BottleneckExcelUtils.setCellNumeric(wsOut, prodR - 1, col - 1, stk.sumRdStk - sumDem + sumArr, preserveFormula);
            BottleneckExcelUtils.setCellNumeric(wsOut, ordR - 1, col - 1,
                    stk.sumStkAll + stk.sumAltStk - sumDem + stk.sumRdOpr, preserveFormula);
        }
    }

    /**
     * 对齐 VBA {@code WriteBlockTailValues}：尾部列落数值。
     *
     * @param includeGapDays 缺料天数须在周表头/天数行/缺口行就绪后写入（数值版仅在整机种末步传 true）
     */
    public void writeBlockTailValues(BottleneckIntegrateContext ctx, Sheet wsOut, int mainR,
                                      int weekCnt, BottleneckMaterialItem mat, boolean includeGapDays) {
        writeBlockTailValues(ctx, wsOut, mainR, weekCnt, mat, includeGapDays, false);
    }

    public void writeBlockTailValues(BottleneckIntegrateContext ctx, Sheet wsOut, int mainR,
                                      int weekCnt, BottleneckMaterialItem mat, boolean includeGapDays,
                                      boolean preserveFormula) {
        if (weekCnt < 1 || ctx.getColGapDays() < 1) {
            return;
        }
        BottleneckOutputColumnMap cols = ctx.getOutCols() != null
                ? ctx.getOutCols() : BottleneckOutputColumnMap.resolve(ctx);
        int ordR = mainR + BottleneckConstants.BLOCK_SIZE - 1;
        int otherR = mainR + 1;
        int periodEnd = BottleneckOutputConditionalFormats.getPeriodDataEndCol(ctx);

        if (includeGapDays && ctx.getColGapDays() > 0) {
            double gap = BottleneckTailGapDaysCalc.compute(ctx, wsOut, cols, mainR, ordR, periodEnd, mat);
            BottleneckExcelUtils.setCellNumeric(wsOut, mainR - 1, ctx.getColGapDays() - 1, gap, preserveFormula);
        }

        String pn = mat == null || mat.getPn() == null ? "" : mat.getPn().trim();
        double moq = 0;
        if (ctx.getColMoq() > 0 && !pn.isEmpty()) {
            moq = BottleneckIntegrateLookup.lookupBomNum(ctx, ctx.getIntegrateModelKey(),
                    mat.getMembers().isEmpty() ? "" : mat.getMembers().get(0).getProc(),
                    pn, ctx.getMatColMoq());
            BottleneckExcelUtils.setCellNumeric(wsOut, mainR - 1, ctx.getColMoq() - 1, moq, preserveFormula);
        }

        double projLt = 0;
        double totalLt = 0;
        double projRepl = 0;
        double totalRepl = 0;
        if (ctx.getColProjLt() > 0) {
            projLt = BottleneckTailValueCalc.ltDemand(wsOut, mainR, otherR, periodEnd, false, cols);
            BottleneckExcelUtils.setCellNumeric(wsOut, mainR - 1, ctx.getColProjLt() - 1, projLt, preserveFormula);
        }
        if (ctx.getColTotalLt() > 0) {
            totalLt = BottleneckTailValueCalc.ltDemand(wsOut, mainR, otherR, periodEnd, true, cols);
            BottleneckExcelUtils.setCellNumeric(wsOut, mainR - 1, ctx.getColTotalLt() - 1, totalLt, preserveFormula);
        }
        if (ctx.getColProjRepl() > 0) {
            projRepl = BottleneckTailValueCalc.rdAllSum(wsOut, mainR, ordR, cols) - projLt;
            BottleneckExcelUtils.setCellNumeric(wsOut, mainR - 1, ctx.getColProjRepl() - 1, projRepl, preserveFormula);
        }
        if (ctx.getColTotalRepl() > 0) {
            totalRepl = BottleneckTailValueCalc.rdAllSum(wsOut, mainR, ordR, cols) - totalLt;
            BottleneckExcelUtils.setCellNumeric(wsOut, mainR - 1, ctx.getColTotalRepl() - 1, totalRepl, preserveFormula);
        }
        if (ctx.getColReplenQty() > 0 && ctx.getColProjRepl() > 0 && ctx.getColTotalRepl() > 0
                && ctx.getColMoq() > 0 && ctx.getColProjLt() > 0) {
            BottleneckTailValueCalc.writeReplenQtyCell(wsOut, mainR - 1, ctx.getColReplenQty() - 1,
                    projRepl, totalRepl, moq, projLt, preserveFormula);
        }
        if (ctx.getColStockKit() > 0) {
            double kit = BottleneckTailValueCalc.stockKitQty(wsOut, mainR, otherR, ordR, cols);
            BottleneckExcelUtils.setCellNumeric(wsOut, mainR - 1, ctx.getColStockKit() - 1, kit, preserveFormula);
        }
        if (ctx.getColRatio() > 0) {
            double ratio = totalLt == 0 ? 0 : projLt / totalLt;
            BottleneckExcelUtils.setCellNumeric(wsOut, mainR - 1, ctx.getColRatio() - 1, ratio, preserveFormula);
        }
        if (ctx.getColOrderNote() > 0 && !preserveFormula) {
            BottleneckExcelUtils.clearCell(wsOut, mainR - 1, ctx.getColOrderNote() - 1);
        }

        if (!preserveFormula) {
            int tailStart = ctx.getColGapDays();
            int tailEnd = BottleneckTailColumnUtils.resolveTailEndCol(ctx);
            if (tailStart > 0 && tailEnd >= tailStart) {
                BottleneckTailColumnUtils.clearBlockTailNonMainRows(wsOut, mainR, tailStart, tailEnd);
            }
        }
    }

    /** 整机种末步：周表头/天数行/缺口行就绪后批量写缺料天数（对齐公式版 {@code applyGroupGapDaysFormulas}） */
    public void applyGroupGapDaysValues(BottleneckIntegrateContext ctx, Sheet wsOut, int matFirstRow,
                                         List<String> grp, int weekCnt) {
        applyGroupGapDaysValues(ctx, wsOut, matFirstRow, grp, weekCnt, false);
    }

    public void applyGroupGapDaysValues(BottleneckIntegrateContext ctx, Sheet wsOut, int matFirstRow,
                                         List<String> grp, int weekCnt, boolean preserveFormula) {
        if (weekCnt < 1 || ctx.getColGapDays() < 1 || grp == null || grp.isEmpty()) {
            return;
        }
        BottleneckOutputColumnMap cols = ctx.getOutCols() != null
                ? ctx.getOutCols() : BottleneckOutputColumnMap.resolve(ctx);
        int periodEnd = BottleneckOutputConditionalFormats.getPeriodDataEndCol(ctx);
        int baseRow = matFirstRow;
        for (String matKey : grp) {
            BottleneckMaterialItem mat = ctx.getMatStore().get(matKey);
            if (mat == null) {
                baseRow += BottleneckConstants.BLOCK_SIZE;
                continue;
            }
            String pn = mat.getPn() == null ? "" : mat.getPn().trim();
            if (!pn.isEmpty()) {
                int ordR = baseRow + BottleneckConstants.BLOCK_SIZE - 1;
                double gap = BottleneckTailGapDaysCalc.compute(ctx, wsOut, cols, baseRow, ordR, periodEnd, mat);
                BottleneckExcelUtils.setCellNumeric(wsOut, baseRow - 1, ctx.getColGapDays() - 1, gap, preserveFormula);
            }
            baseRow += BottleneckConstants.BLOCK_SIZE;
        }
    }

    private static double resolveBlockQty(Sheet ws, int mainR, BottleneckOutputColumnMap cols,
                                           BottleneckMaterialItem mat) {
        if (mat != null) {
            return mat.getQty();
        }
        return blockQtyFirstFromSheet(ws, mainR, cols);
    }

    /** 互替分组用量只取套内首行 */
    private static double blockQtyFirstFromSheet(Sheet ws, int mainR, BottleneckOutputColumnMap cols) {
        return BottleneckExcelUtils.cellDouble(ws, mainR - 1, cols.qty() - 1);
    }

    private static double blockOverFactorFromSheet(Sheet ws, int mainR) {
        double over = BottleneckExcelUtils.cellDouble(ws, mainR - 1, BottleneckConstants.COL_OVER_ISSUE - 1);
        return 1 + over;
    }

    private static GapStockSums calcGapStockSumsFromBlock(Sheet ws, int mainR, int ordR, String factory,
                                                           BottleneckOutputColumnMap cols) {
        GapStockSums s = new GapStockSums();
        for (int r = mainR; r <= ordR; r++) {
            s.sumStkAll += BottleneckExcelUtils.cellDouble(ws, r - 1, cols.rdStk() - 1)
                    + BottleneckExcelUtils.cellDouble(ws, r - 1, cols.rdOpen() - 1);
            s.sumRdOpr += BottleneckExcelUtils.cellDouble(ws, r - 1, cols.rdOpr() - 1);
            s.sumAltStk += BottleneckExcelUtils.cellDouble(ws, r - 1, cols.rdStkM2000() - 1);
            if (BottleneckConstants.STK_FAC_5000.equalsIgnoreCase(factory == null ? "" : factory.trim())) {
                s.sumRdStk += BottleneckExcelUtils.cellDouble(ws, r - 1, cols.rdStkM5000() - 1);
                s.sumAltStk += BottleneckExcelUtils.cellDouble(ws, r - 1, cols.rdStkM5000() - 1);
            } else {
                s.sumRdStk += BottleneckExcelUtils.cellDouble(ws, r - 1, cols.rdStk() - 1)
                        + BottleneckExcelUtils.cellDouble(ws, r - 1, cols.rdStkM2000() - 1);
            }
        }
        return s;
    }

    private static final class GapStockSums {
        double sumRdStk;
        double sumStkAll;
        double sumRdOpr;
        double sumAltStk;
    }
}
