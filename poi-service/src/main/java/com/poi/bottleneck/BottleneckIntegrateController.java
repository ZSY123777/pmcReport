package com.poi.bottleneck;

import com.poi.bottleneck.integrate.BottleneckIntegrateProgressTracker;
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

    @PostMapping("/integrate-formula")
    public DeferredResult<Result<Map<String, Object>>> integrateFormula(@RequestParam("file") MultipartFile file) {
        return submitIntegrate(file, true);
    }

    @PostMapping("/integrate-value")
    public DeferredResult<Result<Map<String, Object>>> integrateValue(@RequestParam("file") MultipartFile file) {
        return submitIntegrate(file, false);
    }

    @GetMapping("/integrate-progress")
    public Result<Map<String, Object>> integrateProgress() {
        return Result.success(BottleneckIntegrateProgressTracker.snapshot().toMap());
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

    private DeferredResult<Result<Map<String, Object>>> submitIntegrate(MultipartFile file, boolean formulaMode) {
        DeferredResult<Result<Map<String, Object>>> deferred = new DeferredResult<>(INTEGRATE_TIMEOUT_MS);
        String modeLabel = formulaMode ? "公式版" : "数值版";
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

        BottleneckIntegrateProgressTracker.reset();
        BottleneckIntegrateProgressTracker.begin(formulaMode ? "formula" : "value");

        bottleneckIntegrateExecutor.execute(() -> {
            try {
                Map<String, Object> meta = formulaMode
                        ? bottleneckIntegrateService.integrateFormulaAndSave(input, origName)
                        : bottleneckIntegrateService.integrateValueAndSave(input, origName);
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
            }
        });
        return deferred;
    }
}
