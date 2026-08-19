package com.poi.splitmonth;

import com.poi.common.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.DeferredResult;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;
import java.util.List;
import java.util.concurrent.Executor;

@Slf4j
@RestController
@RequestMapping("/split-month")
public class SplitMonthController {

    private static final long TIMEOUT_MS = 600_000L;

    @Autowired
    private SplitMonthService splitMonthService;

    @Autowired
    @Qualifier("bottleneckIntegrateExecutor")
    private Executor executor;

    @PostMapping("/preview-first-month")
    public Result<Map<String, Object>> previewFirstMonth(@RequestParam("file") MultipartFile file) {
        try {
            if (file == null || file.isEmpty()) {
                return Result.error("文件不能为空");
            }
            Map<String, Object> meta = splitMonthService.inspectFirstMonth(file.getBytes());
            return Result.success("已识别第一个月表头", meta);
        } catch (Exception e) {
            log.error("识别第一个月表头失败", e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/split-first-month-to-week")
    public DeferredResult<Result<Map<String, Object>>> splitFirstMonthToWeek(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "selected_sheets", required = false) List<String> selectedSheets) {
        DeferredResult<Result<Map<String, Object>>> deferred = new DeferredResult<>(TIMEOUT_MS);
        deferred.onTimeout(() -> {
            log.error("拆月成周超时");
            deferred.setResult(Result.error("拆月成周超时（超过10分钟）"));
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
            log.error("拆月成周读取上传文件失败", e);
            deferred.setResult(Result.error(e.getMessage()));
            return deferred;
        }
        executor.execute(() -> {
            try {
                Map<String, Object> meta = splitMonthService.splitFirstMonthToWeekAndSave(input, origName, selectedSheets);
                deferred.setResult(Result.success("拆月成周完成", meta));
            } catch (Throwable t) {
                String msg = t.getMessage() == null || t.getMessage().isBlank()
                        ? t.getClass().getSimpleName() : t.getMessage();
                log.error("拆月成周失败", t);
                if (!deferred.isSetOrExpired()) {
                    deferred.setResult(Result.error(msg));
                }
            }
        });
        return deferred;
    }

    @DeleteMapping("/history")
    public Result<Map<String, Object>> clearHistory() {
        try {
            Map<String, Object> meta = splitMonthService.clearHistory();
            int total = meta.get("deleted_total") instanceof Number
                    ? ((Number) meta.get("deleted_total")).intValue() : 0;
            return Result.success("已清空 " + total + " 条历史记录", meta);
        } catch (Exception e) {
            log.error("清空拆月成周历史失败", e);
            return Result.error(e.getMessage());
        }
    }
}
