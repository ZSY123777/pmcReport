package com.poi.bottleneck.integrate;



import com.poi.bottleneck.BottleneckConstants;

import com.poi.bottleneck.BottleneckExcelUtils;

import org.apache.poi.ss.usermodel.Sheet;

import org.springframework.stereotype.Component;



import java.util.List;

import java.util.Map;



@Component

public class BottleneckValueBlockHandler implements BottleneckIntegrateBlockHandler {



    private final BottleneckSourceDataLoader sourceDataLoader;

    private final BottleneckMaterialBlockValueWriter blockValueWriter;

    private final BottleneckValueBlockApplier blockApplier;



    public BottleneckValueBlockHandler(BottleneckSourceDataLoader sourceDataLoader,

                                        BottleneckMaterialBlockValueWriter blockValueWriter,

                                        BottleneckValueBlockApplier blockApplier) {

        this.sourceDataLoader = sourceDataLoader;

        this.blockValueWriter = blockValueWriter;

        this.blockApplier = blockApplier;

    }



    @Override

    public void buildOutputWeekHeaders(BottleneckIntegrateContext ctx, Sheet wsOut, int weekCnt) {
        BottleneckOutputWeekHeaderBuilder.buildForValue(ctx, wsOut, weekCnt);
    }

    @Override
    public void rebuildOutputWeekHeaders(BottleneckIntegrateContext ctx, Sheet wsOut, int weekCnt) {
        BottleneckOutputWeekHeaderBuilder.buildForValue(ctx, wsOut, weekCnt);
    }



    @Override

    public void writeProcGroupHeader(BottleneckIntegrateContext ctx, Sheet wsOut, String modelKey,

                                      int targetRow, String planProc, int weekCnt, int planRow) {

        BottleneckProcGroupHeaderValueWriter.write(ctx, wsOut, targetRow, planProc, weekCnt, planRow);

    }



    @Override

    public void onOutputSheetReady(BottleneckIntegrateContext ctx, String modelKey, Sheet wsOut, int weekCnt) {

        sourceDataLoader.loadForModel(ctx, modelKey, wsOut, weekCnt);

        BottleneckOutputWeekMetaWriter.hideWeekMetaRows(wsOut);

    }



    @Override

    public void writeMaterialBlock(BottleneckIntegrateContext ctx, Sheet wsOut, int baseRow,

                                    BottleneckMaterialItem mat, String modelKey, String planProc,

                                    int weekCnt, int planDataRow) {

        blockValueWriter.write(ctx, wsOut, baseRow, mat, modelKey, planProc, weekCnt);

    }



    @Override

    public void applyMaterialBlock(BottleneckIntegrateContext ctx, Sheet wsOut, int baseRow,

                                    int weekCnt, int planDataRow, String factory, BottleneckMaterialItem mat) {

        blockApplier.applyBlockValues(ctx, wsOut, baseRow, weekCnt, planDataRow, factory);

    }



    @Override

    public void afterProcGroupBlocks(BottleneckIntegrateContext ctx, Sheet wsOut, int matFirstRow, List<String> grp,

                                      int weekCnt) {

        int baseRow = matFirstRow;

        for (String matKey : grp) {

            BottleneckMaterialItem mat = ctx.getMatStore().get(matKey);

            if (mat == null) {

                baseRow += BottleneckConstants.BLOCK_SIZE;

                continue;

            }

            String pn = mat.getPn() == null ? "" : mat.getPn().trim();

            if (!pn.isEmpty()) {

                blockApplier.writeBlockTailValues(ctx, wsOut, baseRow, weekCnt, mat, false);

            }

            baseRow += BottleneckConstants.BLOCK_SIZE;

        }

    }



    @Override

    public void finishModel(BottleneckIntegrateContext ctx, Sheet wsOut, String modelKey,

                            List<String> procOrder, Map<String, List<String>> procItems,

                            int weekCnt, int lastDataRow, int firstMatRow) {

        rebuildOutputWeekHeaders(ctx, wsOut, weekCnt);

        BottleneckLayoutEmbedEnsurer.copyTailHeaderRowFromEmbed(ctx, wsOut, ctx.getWorkbook());

        int periodEnd = BottleneckOutputConditionalFormats.getPeriodDataEndCol(ctx);

        int weekStart = ctx.getOutCols() != null ? ctx.getOutCols().weekStart() : BottleneckConstants.COL_WEEK_START;

        BottleneckOutputConditionalFormats.applyOrdGapWeekColumnColors(

                wsOut, ctx, procOrder, procItems, weekStart, periodEnd, lastDataRow);

        BottleneckOutputWeekMetaWriter.hideWeekMetaRows(wsOut);

        int tailBaseRow = BottleneckConstants.OUT_ROW_DATA_START;

        for (String planProc : procOrder) {

            List<String> grp = procItems.get(planProc);

            if (grp == null || grp.isEmpty()) {

                continue;

            }

            tailBaseRow += BottleneckConstants.GROUP_HDR_ROWS;

            int baseRow = tailBaseRow;

            for (String matKey : grp) {

                BottleneckMaterialItem mat = ctx.getMatStore().get(matKey);

                if (mat != null) {

                    String pn = mat.getPn() == null ? "" : mat.getPn().trim();

                    if (!pn.isEmpty()) {

                        blockApplier.writeBlockTailValues(ctx, wsOut, baseRow, weekCnt, mat, false);

                    }

                }

                baseRow += BottleneckConstants.BLOCK_SIZE;

            }

            blockApplier.applyGroupGapDaysValues(ctx, wsOut, tailBaseRow, grp, weekCnt);

            tailBaseRow = baseRow;

        }

        if (ctx.getOpLog() != null) {

            double s1 = BottleneckExcelUtils.cellDouble(wsOut, BottleneckConstants.ROW_LT_DAYS - 1, weekStart - 1);

            ctx.getOpLog().step("周表头", "天数行数值 S1=" + s1 + " 周数=" + weekCnt);

        }

    }



    @Override

    public void prepareForValidate(BottleneckIntegrateContext ctx, Sheet wsOut, String modelKey,

                                    List<String> procOrder, Map<String, List<String>> procItems) {
        BottleneckOutputStockColumnFormats.applyForModel(ctx, wsOut, procOrder, procItems);
    }

    @Override

    public void validateOutputSheet(BottleneckIntegrateContext ctx, Sheet wsOut, int nMat, int firstMatRow) {

        if (firstMatRow > 0 && ctx.getColGapDays() > 0) {

            String f = BottleneckExcelUtils.cellFormulaText(wsOut, firstMatRow - 1, ctx.getColGapDays() - 1);

            if (f != null && !f.isEmpty()) {

                throw new IllegalStateException("输出表「" + wsOut.getSheetName() + "」缺料天数列仍为公式");

            }

        }

        if (firstMatRow > 0) {

            BottleneckOutputColumnMap cols = ctx.getOutCols() != null

                    ? ctx.getOutCols() : BottleneckOutputColumnMap.resolve(ctx);

            java.util.List<String> missing = BottleneckTailColumnRegistry.findMissingValueTailCells(

                    ctx, wsOut, firstMatRow, cols);

            if (!missing.isEmpty()) {

                throw new IllegalStateException("输出表「" + wsOut.getSheetName() + "」数值版尾部列缺失: "

                        + String.join(", ", missing));

            }

        }

        if (ctx.getOpLog() != null) {

            ctx.getOpLog().step("write", "表「" + wsOut.getSheetName() + "」料号块=" + nMat

                    + " 尾部列=" + BottleneckTailColumnRegistry.formatTailHeaderMap(ctx)

                    + " 模式=数值");

        }

    }



    @Override

    public String modeTag() {

        return "数值";

    }

}

