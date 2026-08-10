package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import org.apache.poi.ss.usermodel.Sheet;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 公式版块处理器：仅写 Excel 公式，不写 Java 预计算缓存 {@code <v>}。
 */
@Component
public class BottleneckFormulaBlockHandler implements BottleneckIntegrateBlockHandler {

    private final BottleneckIntegrateFormulaEngine formulaEngine;
    private final BottleneckCacheSheetWriter cacheSheetWriter;

    public BottleneckFormulaBlockHandler(BottleneckIntegrateFormulaEngine formulaEngine,
                                          BottleneckCacheSheetWriter cacheSheetWriter) {
        this.formulaEngine = formulaEngine;
        this.cacheSheetWriter = cacheSheetWriter;
    }

    @Override
    public void buildOutputWeekHeaders(BottleneckIntegrateContext ctx, Sheet wsOut, int weekCnt) {
        BottleneckOutputWeekHeaderBuilder.buildForFormula(ctx, wsOut, weekCnt);
    }

    @Override
    public void rebuildOutputWeekHeaders(BottleneckIntegrateContext ctx, Sheet wsOut, int weekCnt) {
        BottleneckOutputWeekHeaderBuilder.buildForFormula(ctx, wsOut, weekCnt);
        BottleneckOutputWeekHeaderBuilder.reapplyLtDaysFromHeaders(ctx, wsOut, weekCnt);
        BottleneckOutputWeekHeaderBuilder.ensureLtDaysFormulas(ctx, wsOut, weekCnt);
    }

    @Override
    public void writeProcGroupHeader(BottleneckIntegrateContext ctx, Sheet wsOut, String modelKey,
                                      int targetRow, String planProc, int weekCnt, int planRow) {
        BottleneckProcGroupHeaderFormulaWriter.write(ctx, wsOut, modelKey, targetRow, planProc, weekCnt, planRow);
    }

    @Override
    public void onOutputSheetReady(BottleneckIntegrateContext ctx, String modelKey, Sheet wsOut, int weekCnt) {
        BottleneckFormulaContext.forOutput(ctx, wsOut, weekCnt);
        cacheSheetWriter.writeModelScope(ctx, modelKey, wsOut, weekCnt);
        BottleneckOutputWeekMetaWriter.write(ctx, wsOut, weekCnt);
    }

    @Override
    public void writeMaterialBlock(BottleneckIntegrateContext ctx, Sheet wsOut, int baseRow,
                                   BottleneckMaterialItem mat, String modelKey, String planProc,
                                   int weekCnt, int planDataRow) {
        formulaEngine.writeMaterialBlockFormula(ctx, wsOut, baseRow, mat, modelKey, planProc, weekCnt, planDataRow);
        formulaEngine.ensureStockFormulasForBlock(ctx, wsOut, baseRow, mat, modelKey, planProc);
    }

    @Override
    public void applyMaterialBlock(BottleneckIntegrateContext ctx, Sheet wsOut, int baseRow,
                                   int weekCnt, int planDataRow, String factory, BottleneckMaterialItem mat) {
        formulaEngine.applyBlockFormulas(ctx, wsOut, baseRow, weekCnt, planDataRow, factory, mat);
    }

    @Override
    public void afterProcGroupBlocks(BottleneckIntegrateContext ctx, Sheet wsOut, int matFirstRow, List<String> grp,
                                      int weekCnt) {
        formulaEngine.reapplyGroupTailFormulas(ctx, wsOut, matFirstRow, grp);
        formulaEngine.reapplyStockFormulasForGroup(ctx, wsOut, matFirstRow, grp);
    }

    @Override
    public void finishModel(BottleneckIntegrateContext ctx, Sheet wsOut, String modelKey,
                            List<String> procOrder, Map<String, List<String>> procItems,
                            int weekCnt, int lastDataRow, int firstMatRow) {
        formulaEngine.finishModelFormulaTail(ctx, wsOut, modelKey, procOrder, procItems, weekCnt, firstMatRow);
        BottleneckOutputWeekHeaderBuilder.reapplyLtDaysFromHeaders(ctx, wsOut, weekCnt);
        BottleneckOutputWeekHeaderBuilder.ensureLtDaysFormulas(ctx, wsOut, weekCnt);
    }

    @Override
    public void prepareForValidate(BottleneckIntegrateContext ctx, Sheet wsOut, String modelKey,
                                    List<String> procOrder, Map<String, List<String>> procItems) {
        formulaEngine.reapplyStockFormulasForModel(ctx, wsOut, modelKey, procOrder, procItems);
    }

    @Override
    public void validateOutputSheet(BottleneckIntegrateContext ctx, Sheet wsOut, int nMat, int firstMatRow) {
        formulaEngine.validateFormulaOutputSheet(ctx, wsOut, nMat, firstMatRow);
    }

    @Override
    public String modeTag() {
        return "公式";
    }
}
