package com.poi.bottleneck;

import com.poi.bottleneck.integrate.BottleneckIntegrateProgressTracker;
import com.poi.bottleneck.integrate.BottleneckSampleTemplateBuilder;
import com.poi.bottleneck.integrate.BottleneckSelectedModelsParam;
import com.poi.common.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.DeferredResult;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletResponse;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executor;

/**
 * 瓶颈明细汇总 — 后端集成接口。
 */
@Slf4j
@RestController
@RequestMapping("/bottleneck")
public class BottleneckIntegrateController {

    private static final long INTEGRATE_TIMEOUT_MS = 600_000L;

    @Autowired
    private BottleneckIntegrateService bottleneckIntegrateService;

    @Autowired
    @Qualifier("bottleneckIntegrateExecutor")
    private Executor bottleneckIntegrateExecutor;

    @GetMapping("/template/download")
    public void downloadTemplate(HttpServletResponse response) {
        try {
            byte[] bytes = BottleneckSampleTemplateBuilder.buildWorkbookBytes();
            String fileName = BottleneckSampleTemplateBuilder.defaultFileName();
            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setContentLength(bytes.length);
            String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
            response.setHeader("Content-Disposition",
                    "attachment; filename=\"" + fileName + "\"; filename*=UTF-8''" + encoded);
            try (OutputStream out = response.getOutputStream()) {
                out.write(bytes);
                out.flush();
            }
        } catch (Exception e) {
            log.error("瓶颈明细模板下载失败", e);
            response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
        }
    }

    @PostMapping("/preview-models")
    public Result<Map<String, Object>> previewModels(@RequestParam("file") MultipartFile file) {
        try {
            Map<String, Object> meta = bottleneckIntegrateService.previewIntegratableModels(file);
            return Result.success(meta);
        } catch (Exception e) {
            log.error("瓶颈集成机种预览失败", e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/integrate-formula")
    public DeferredResult<Result<Map<String, Object>>> integrateFormula(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "selected_models_json", required = false) String selectedModelsJson,
            @RequestParam(value = "selected_models", required = false) List<String> selectedModels,
            @RequestParam(value = "progress_job_id", required = false) String progressJobId) {
        return submitIntegrate(file, true, true,
                BottleneckSelectedModelsParam.resolve(selectedModelsJson, selectedModels), progressJobId);
    }

    /**
     * 公式版集成，逻辑与 {@link #integrateFormula} 相同，仅单料号不合并 I 列（BOM料号）。
     */
    @PostMapping("/integrate-formula-unmerge-pn")
    public DeferredResult<Result<Map<String, Object>>> integrateFormulaUnmergePn(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "selected_models_json", required = false) String selectedModelsJson,
            @RequestParam(value = "selected_models", required = false) List<String> selectedModels,
            @RequestParam(value = "progress_job_id", required = false) String progressJobId) {
        return submitIntegrate(file, true, false,
                BottleneckSelectedModelsParam.resolve(selectedModelsJson, selectedModels), progressJobId);
    }

    @PostMapping("/integrate-value")
    public DeferredResult<Result<Map<String, Object>>> integrateValue(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "selected_models_json", required = false) String selectedModelsJson,
            @RequestParam(value = "selected_models", required = false) List<String> selectedModels,
            @RequestParam(value = "progress_job_id", required = false) String progressJobId) {
        return submitIntegrate(file, false, true,
                BottleneckSelectedModelsParam.resolve(selectedModelsJson, selectedModels), progressJobId);
    }

    @GetMapping("/integrate-progress")
    public Result<Map<String, Object>> integrateProgress(
            @RequestParam(value = "jobId", required = false) String jobId) {
        return Result.success(BottleneckIntegrateProgressTracker.snapshot(jobId).toMap());
    }

    @DeleteMapping("/history")
    public Result<Map<String, Object>> clearHistory() {
        try {
            Map<String, Object> meta = bottleneckIntegrateService.clearIntegrateHistory();
            int total = meta.get("deleted_total") instanceof Number
                    ? ((Number) meta.get("deleted_total")).intValue() : 0;
            return Result.success("已清空 " + total + " 条历史记录", meta);
        } catch (Exception e) {
            log.error("清空瓶颈集成历史失败", e);
            return Result.error(e.getMessage());
        }
    }

    private DeferredResult<Result<Map<String, Object>>> submitIntegrate(MultipartFile file, boolean formulaMode,
                                                                          boolean mergePnColumn,
                                                                          List<String> selectedModels,
                                                                          String progressJobId) {
        DeferredResult<Result<Map<String, Object>>> deferred = new DeferredResult<>(INTEGRATE_TIMEOUT_MS);
        String modeLabel = !formulaMode
                ? "数值版"
                : (mergePnColumn ? "公式版" : "不合并单元格公式版");
        log.info("瓶颈集成({}) 收到 selected_models={}", modeLabel,
                selectedModels == null ? "(null)" : selectedModels);
        deferred.onTimeout(() -> {
            log.error("瓶颈集成({})超时", modeLabel);
            deferred.setResult(Result.error("集成超时（超过10分钟）"));
        });

        final byte[] input;
        final String origName;
        try {
            if (file == null || file.isEmpty()) {
                deferred.setResult(Result.error("文件不能为空"));
                return deferred;
            }
            input = file.getBytes();
            origName = file.getOriginalFilename();
        } catch (Exception e) {
            log.error("瓶颈集成({})读取上传文件失败", modeLabel, e);
            deferred.setResult(Result.error(e.getMessage()));
            return deferred;
        }

        String modeKey = formulaMode
                ? (mergePnColumn ? "formula" : "formula-unmerge")
                : "value";
        String jobId = BottleneckIntegrateProgressTracker.begin(modeKey, progressJobId);
        BottleneckIntegrateProgressTracker.unbind();

        bottleneckIntegrateExecutor.execute(() -> {
            BottleneckIntegrateProgressTracker.bind(jobId);
            try {
                Map<String, Object> meta = formulaMode
                        ? bottleneckIntegrateService.integrateFormulaAndSave(
                                input, origName, selectedModels, mergePnColumn)
                        : bottleneckIntegrateService.integrateValueAndSave(input, origName, selectedModels);
                BottleneckIntegrateProgressTracker.end(true, modeLabel + "集成完成");
                deferred.setResult(Result.success(modeLabel + "集成完成", meta));
            } catch (Throwable t) {
                // OutOfMemoryError 等属于 Error，不能只 catch Exception，否则 DeferredResult 永不结束，前端一直「执行中」
                String msg = t instanceof OutOfMemoryError
                        ? "内存不足（落盘 OOM）。源表含十数万物料行时 XSSF 峰值常需 6～8g，请用 -Xmx8g 启动后重试"
                        : (t.getMessage() == null || t.getMessage().isBlank()
                        ? t.getClass().getSimpleName() : t.getMessage());
                log.error("瓶颈集成({})失败", modeLabel, t);
                if (!BottleneckIntegrateProgressTracker.snapshot().isFinished()) {
                    BottleneckIntegrateProgressTracker.end(false, msg);
                }
                if (!deferred.isSetOrExpired()) {
                    deferred.setResult(Result.error(msg));
                }
            } finally {
                BottleneckIntegrateProgressTracker.unbind();
            }
        });
        return deferred;
    }
}
