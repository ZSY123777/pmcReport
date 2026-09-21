package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckExcelUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.util.IOUtils;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.util.List;

/**
 * 集成数据（数值版）：共用编排 + 数值块写入。
 * <p>机种归属 / {@code _L1Meta} 用量键与公式版、不合并公式版同一套（{@link BottleneckCacheSheetWriter#writeGlobal}）。
 */
@Component
@Slf4j
@RequiredArgsConstructor
public class BottleneckIntegrateValueEngine {

    private final BottleneckIntegrateModelRunner modelRunner;
    private final BottleneckIntegrateWorkbookFinisher workbookFinisher;
    private final BottleneckCacheSheetWriter cacheSheetWriter;
    private final BottleneckValueBlockHandler valueBlockHandler;

    public BottleneckIntegrateResult integrate(byte[] inputBytes) throws Exception {
        return integrate(inputBytes, null);
    }

    public BottleneckIntegrateResult integrate(byte[] inputBytes, List<String> selectedModels) throws Exception {
        IOUtils.setByteArrayMaxOverride(512 * 1024 * 1024);
        BottleneckHeapDiag.mark("VALUE_OPEN_WB");
        Workbook wb;
        try (ByteArrayInputStream in = new ByteArrayInputStream(inputBytes)) {
            wb = WorkbookFactory.create(in);
        }
        BottleneckHeapDiag.mark("VALUE_WB_OPENED", "sheets=" + wb.getNumberOfSheets());
        BottleneckIntegrateOpLog opLog = new BottleneckIntegrateOpLog(wb);
        opLog.beginOp("集成数据(数值版)");
        BottleneckIntegrateFileLog.beginSession("集成数据(数值版)");
        BottleneckIntegrateResult result = new BottleneckIntegrateResult();
        BottleneckIntegrateContext ctx = new BottleneckIntegrateContext();
        try {
            ctx.setWorkbook(wb);
            ctx.setSourceWorkbookBytes(inputBytes);
            ctx.setOpLog(opLog);

            opLog.step("init", "开始解析工作簿，Sheet数=" + wb.getNumberOfSheets());
            BottleneckSheetResolver.resolve(ctx);
            BottleneckLayoutEmbedEnsurer.ensureReady(ctx);
            BottleneckLayoutEmbedEnsurer.requireForIntegrate(ctx);
            BottleneckSheetResolver.validateForIntegrate(ctx);
            BottleneckUserSheetCatalog.logTemplateAndBindings(ctx);

            int[] bomStats = new int[3];
            String bomErr = BottleneckBomAltGroupRunner.run(ctx.getWsBom(), bomStats);
            if (bomErr != null && !bomErr.isEmpty()) {
                throw new IllegalStateException("BOM替代组分组失败：" + bomErr);
            }

            BottleneckColumnMapResolver.prepareAll(ctx);

            // 与公式版一致：先定投产机种集，再 writeGlobal（预读 + _L1Meta 用量键）
            StringBuilder planSkipLog = new StringBuilder();
            List<String> models = modelRunner.prepareIntegratableModels(ctx, planSkipLog);
            if (planSkipLog.length() > 0) {
                opLog.warn("略过", "投产计划机种未匹配BOM:\n" + planSkipLog);
            }
            if (models.isEmpty()) {
                String msg = modelRunner.buildNoIntegratableModelsMsg(ctx, planSkipLog);
                opLog.fail("init", msg);
                throw new IllegalStateException(msg);
            }
            List<String> allModels = models;
            models = BottleneckIntegrateModelRunner.filterSelectedModels(allModels, selectedModels);
            if (models.isEmpty()) {
                String msg = BottleneckIntegrateModelRunner.buildEmptySelectionMsg(allModels, selectedModels);
                opLog.fail("init", msg);
                throw new IllegalStateException(msg);
            }

            cacheSheetWriter.writeGlobal(ctx);
            opLog.step("init", "可集成机种数=" + models.size()
                    + " → " + String.join(" | ", models)
                    + "；源表预读 " + ctx.getSourceData().summaryLine());
            BottleneckHeapDiag.mark("VALUE_MODELS_READY", "models=" + models.size());

            // 不删除任何原有 Sheet；机种表重名时由 prepareOutputSheet 用「机种名（2）」新建
            opLog.step("init", "保留原有 Sheet；输出表重名则使用（2）（3）…后缀");

            int nMatAll = 0;
            int nModelsDone = 0;
            StringBuilder modelSkipLog = new StringBuilder();

            for (String modelKey : models) {
                ctx.setModelKeyLit(BottleneckExcelUtils.formulaLit(modelKey));
                int nMat = modelRunner.integrateOneModel(
                        ctx, modelKey, result, modelSkipLog, valueBlockHandler);
                if (nMat > 0) {
                    nMatAll += nMat;
                    nModelsDone++;
                }
            }
            BottleneckHeapDiag.mark("VALUE_MODELS_DONE",
                    "modelsDone=" + nModelsDone + " blocks=" + nMatAll);

            if (modelSkipLog.length() > 0) {
                opLog.warn("略过", "机型未写入:\n" + modelSkipLog);
            }
            if (nMatAll == 0) {
                String msg = "未集成任何物料块";
                opLog.fail("write", msg + "\n" + modelSkipLog);
                throw new IllegalStateException(msg);
            }

            result.setModelsDone(nModelsDone);
            result.setMaterialsIntegrated(nMatAll);
            result.setSummary("机型=" + nModelsDone + "|料号块=" + nMatAll + "|模式=数值");
            if (modelSkipLog.length() > 0) {
                result.setSkipLog(modelSkipLog.toString());
            }
            opLog.step("数据量", result.getSummary(), "SUM");
            ctx.releaseHeavyCachesBeforeWrite();
            BottleneckHeapDiag.mark("VALUE_BEFORE_FINISH");
            BottleneckIntegrateResult finished = workbookFinisher.finishValue(wb, result, ctx);
            BottleneckHeapDiag.mark("VALUE_AFTER_FINISH",
                    "bytes=" + (finished.getWorkbookBytes() == null ? 0 : finished.getWorkbookBytes().length));
            opLog.endOp("OK", result.getSummary());
            BottleneckIntegrateFileLog.endSession("OK", result.getSummary());
            return finished;
        } catch (Exception e) {
            log.error("瓶颈集成(数值版)异常", e);
            BottleneckIntegrateFileLog.endSession("失败", e.getMessage());
            if (!opLog.isEnded()) {
                opLog.fail("异常", e.getClass().getSimpleName() + ": " + e.getMessage());
            }
            throw e;
        } finally {
            BottleneckExcelUtils.clearStyleCaches();
        }
    }
}
