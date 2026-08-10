package com.poi.service.tuv;

import com.poi.service.TuvFormulaResetService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 异步执行瓶颈汇总处理，并记录进度供轮询。
 */
@Slf4j
@Service
public class TuvFormulaJobService {

    private static final long JOB_TTL_MS = 60 * 60 * 1000L;

    private final ExecutorService executor = Executors.newCachedThreadPool(r -> {
        Thread t = new Thread(r, "tuv-formula-async");
        t.setDaemon(true);
        return t;
    });

    private final ConcurrentHashMap<String, JobEntry> jobs = new ConcurrentHashMap<>();

    @Autowired
    private TuvFormulaResetService tuvFormulaResetService;

    public String submit(MultipartFile file, int startSheetNumber, int endSheetNumber, boolean printTColumnFormulas) throws Exception {
        byte[] bytes = file.getBytes();
        if (bytes == null || bytes.length == 0) {
            throw new IllegalArgumentException("文件为空");
        }
        String originalFilename = file.getOriginalFilename();
        String jobId = UUID.randomUUID().toString().replace("-", "");
        TuvFormulaJobStatus status = new TuvFormulaJobStatus();
        status.setPercent(0);
        status.setStage("已排队");
        jobs.put(jobId, new JobEntry(status, System.currentTimeMillis()));

        executor.submit(() -> runJob(jobId, bytes, originalFilename, startSheetNumber, endSheetNumber, printTColumnFormulas));
        return jobId;
    }

    public TuvFormulaJobStatus getStatus(String jobId) {
        evictStale();
        JobEntry entry = jobs.get(jobId);
        if (entry == null) {
            TuvFormulaJobStatus missing = new TuvFormulaJobStatus();
            missing.setFailed(true);
            missing.setDone(true);
            missing.setError("任务不存在或已过期");
            return missing;
        }
        return copy(entry.status);
    }

    private void runJob(String jobId, byte[] bytes, String originalFilename, int startSheetNumber, int endSheetNumber, boolean printTColumnFormulas) {
        JobEntry entry = jobs.get(jobId);
        if (entry == null) {
            return;
        }
        TuvFormulaJobStatus s = entry.status;
        try {
            s.setStage("正在打开工作簿");
            s.setPercent(5);

            TuvFormulaProgressReporter reporter = (percent, stage) -> {
                s.setPercent(percent);
                s.setStage(stage);
                log.info("TuvFormula 任务进度 jobId={}, progress={}%, stage={}", jobId, percent, stage);
            };

            Map<String, Object> result = tuvFormulaResetService.calculateAndResetFormula(
                    bytes, originalFilename, startSheetNumber, endSheetNumber, reporter, printTColumnFormulas);

            s.setFileId((Integer) result.get("file_id"));
            s.setFileName((String) result.get("file_name"));
            s.setPercent(100);
            s.setStage("完成");
            s.setDone(true);
        } catch (Exception e) {
            log.error("TuvFormula 异步任务失败 jobId={}", jobId, e);
            s.setFailed(true);
            s.setDone(true);
            s.setPercent(100);
            s.setStage("失败");
            s.setError(e.getMessage() != null ? e.getMessage() : e.toString());
        }
    }

    private static TuvFormulaJobStatus copy(TuvFormulaJobStatus src) {
        TuvFormulaJobStatus d = new TuvFormulaJobStatus();
        d.setPercent(src.getPercent());
        d.setStage(src.getStage());
        d.setDone(src.isDone());
        d.setFailed(src.isFailed());
        d.setError(src.getError());
        d.setFileId(src.getFileId());
        d.setFileName(src.getFileName());
        return d;
    }

    private void evictStale() {
        long now = System.currentTimeMillis();
        jobs.entrySet().removeIf(e -> now - e.getValue().createdAt > JOB_TTL_MS);
    }

    private static class JobEntry {
        final TuvFormulaJobStatus status;
        final long createdAt;

        JobEntry(TuvFormulaJobStatus status, long createdAt) {
            this.status = status;
            this.createdAt = createdAt;
        }
    }
}
