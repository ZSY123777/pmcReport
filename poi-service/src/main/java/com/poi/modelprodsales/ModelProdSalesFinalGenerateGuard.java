package com.poi.modelprodsales;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 生成产销 / 汇总进行中任务登记：刷新页面后仍可通过 status / history 看到「生成中」。
 * 进程内有效；服务重启后清空。
 */
public final class ModelProdSalesFinalGenerateGuard {

    public static final String KIND_EXPORT_FINAL = "export_final";
    public static final String KIND_ROLLUP = "rollup";
    /** 生成下月（滚动入库） */
    public static final String KIND_ROLL_NEXT = "roll_next";

    private static final ConcurrentHashMap<String, Job> JOBS = new ConcurrentHashMap<>();
    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

    private ModelProdSalesFinalGenerateGuard() {
    }

    public static final class Job {
        final String id;
        final String kind;
        final String username;
        final String mode;
        final String period;
        final String fileName;
        final long startedAtMs;
        volatile String step = "准备";
        volatile long stepAtMs;

        Job(String id, String kind, String username, String mode, String period, String fileName) {
            this.id = id;
            this.kind = kind == null ? "" : kind;
            this.username = username == null ? "" : username.trim();
            this.mode = mode == null ? "" : mode.trim();
            this.period = period == null ? "" : period.trim();
            this.fileName = fileName == null ? "" : fileName.trim();
            this.startedAtMs = System.currentTimeMillis();
            this.stepAtMs = this.startedAtMs;
        }
    }

    private static final ThreadLocal<String> CURRENT = new ThreadLocal<String>();

    /**
     * 登记进行中任务；返回 jobId，结束时 {@link #end(String)}。
     */
    public static String begin(String kind, String username, String mode, String period, String fileName) {
        String id = UUID.randomUUID().toString().replace("-", "");
        JOBS.put(id, new Job(id, kind, username, mode, period, fileName));
        CURRENT.set(id);
        return id;
    }

    /** 当前生成线程正在做的步骤，供页面耗时监控轮询。 */
    public static void noteCurrent(String step) {
        String id = CURRENT.get();
        if (id == null || step == null || step.isEmpty()) {
            return;
        }
        Job job = JOBS.get(id);
        if (job == null) {
            return;
        }
        job.step = step;
        job.stepAtMs = System.currentTimeMillis();
    }

    public static void end(String jobId) {
        if (jobId != null) {
            JOBS.remove(jobId);
            if (jobId.equals(CURRENT.get())) {
                CURRENT.remove();
            }
        }
    }

    /** 兼容旧 try-with-resources：进入时登记，close 时结束。 */
    public static AutoCloseable tryEnter(String username) {
        String id = begin(KIND_EXPORT_FINAL, username, "", "", "生成中…");
        return () -> end(id);
    }

    public static Map<String, Object> snapshot() {
        List<Map<String, Object>> jobs = listRunningJobRows(null);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("busy", !jobs.isEmpty());
        out.put("running_count", jobs.size());
        out.put("jobs", jobs);
        if (jobs.isEmpty()) {
            out.put("holder_username", null);
            out.put("started_at_epoch_ms", null);
            out.put("elapsed_sec", null);
            out.put("message", "当前无进行中的生成任务");
        } else {
            Map<String, Object> first = jobs.get(0);
            out.put("holder_username", first.get("uploader_username"));
            out.put("started_at_epoch_ms", first.get("started_at_epoch_ms"));
            out.put("elapsed_sec", first.get("elapsed_sec"));
            out.put("step", first.get("step"));
            out.put("step_elapsed_sec", first.get("step_elapsed_sec"));
            out.put("message", "有 " + jobs.size() + " 个任务生成中：" + first.get("step"));
        }
        return out;
    }

    /**
     * 进行中任务转成与 history 行同结构，便于前端直接拼进列表。
     *
     * @param kindFilter 仅某类；null=全部
     */
    public static List<Map<String, Object>> listRunningJobRows(String kindFilter) {
        long now = System.currentTimeMillis();
        List<Job> snapshot = new ArrayList<>(JOBS.values());
        snapshot.sort((a, b) -> Long.compare(b.startedAtMs, a.startedAtMs));
        List<Map<String, Object>> out = new ArrayList<>();
        for (Job job : snapshot) {
            if (kindFilter != null && !kindFilter.equals(job.kind)) {
                continue;
            }
            out.add(toHistoryRow(job, now));
        }
        return out;
    }

    private static Map<String, Object> toHistoryRow(Job job, long nowMs) {
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("job_id", job.id);
        row.put("run_status", "running");
        row.put("file_id", null);
        row.put("file_name", displayFileName(job));
        row.put("uploader_username", job.username.isEmpty() ? null : job.username);
        row.put("upload_time", TIME_FMT.format(Instant.ofEpochMilli(job.startedAtMs)));
        row.put("started_at_epoch_ms", job.startedAtMs);
        row.put("elapsed_sec", Math.max(0L, (nowMs - job.startedAtMs) / 1000L));
        row.put("elapsed_ms", Long.valueOf(Math.max(0L, nowMs - job.startedAtMs)));
        row.put("step", job.step);
        row.put("step_elapsed_sec", Math.max(0L, (nowMs - job.stepAtMs) / 1000L));
        row.put("period", job.period.isEmpty() ? null : job.period);
        row.put("sheet_name", job.period.isEmpty() ? null : job.period);
        row.put("kind", job.kind);
        row.put("mode", job.mode.isEmpty() ? null : job.mode);
        if (KIND_ROLLUP.equals(job.kind)) {
            boolean data = "data".equalsIgnoreCase(job.mode);
            row.put("mode_label", data ? "汇总（纯数据）·生成中" : "汇总（带公式）·生成中");
            row.put("file_category", "model_prod_sales_rollup_running");
        } else if (KIND_ROLL_NEXT.equals(job.kind)) {
            if ("edited".equalsIgnoreCase(job.mode)) {
                row.put("mode_label", "生成下月·手改·生成中");
                row.put("file_category", ModelProdSalesService.FILE_CATEGORY_EDITED);
                row.put("source_type", "edited_upload");
                row.put("source_label", "手改上传");
            } else if ("data".equalsIgnoreCase(job.mode)) {
                row.put("mode_label", "生成下月·数据版·生成中");
                row.put("file_category", ModelProdSalesService.FILE_CATEGORY_DATA);
            } else {
                row.put("mode_label", "生成下月·公式版·生成中");
                row.put("file_category", ModelProdSalesService.FILE_CATEGORY_FORMULA);
            }
        } else {
            boolean data = "data".equalsIgnoreCase(job.mode);
            row.put("mode_label", data ? "数据版·生成中" : "公式版·生成中");
            row.put("file_category", data
                    ? ModelProdSalesService.FILE_CATEGORY_DATA
                    : ModelProdSalesService.FILE_CATEGORY_FORMULA);
        }
        return row;
    }

    private static String displayFileName(Job job) {
        if (job.fileName != null && !job.fileName.isEmpty()) {
            return job.fileName;
        }
        String period = job.period.isEmpty() ? "" : (job.period + " ");
        if (KIND_ROLLUP.equals(job.kind)) {
            return period + "汇总生成中…";
        }
        if (KIND_ROLL_NEXT.equals(job.kind)) {
            return period + "生成下月中…";
        }
        return period + "产销表生成中…";
    }

    static boolean isHeld() {
        return !JOBS.isEmpty();
    }

    static String holder() {
        for (Job job : JOBS.values()) {
            if (!job.username.isEmpty()) {
                return job.username;
            }
        }
        return null;
    }
}
