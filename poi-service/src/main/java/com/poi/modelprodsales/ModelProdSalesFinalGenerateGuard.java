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
        /** 已走过的步骤（含进行中）：name / elapsed_sec / status（done|running），供页面逐行罗列。 */
        final List<Map<String, Object>> steps = new java.util.concurrent.CopyOnWriteArrayList<>();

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

    /**
     * 开跑前一次性种满步骤（pending）。之后 {@link #noteCurrent} 只改状态，不再中途往列表尾追加新行
     * （对不上预告名时才兜底追加，避免旧调用方丢步骤）。
     */
    public static void planSteps(List<String> names) {
        String id = CURRENT.get();
        if (id == null || names == null || names.isEmpty()) {
            return;
        }
        Job job = JOBS.get(id);
        if (job == null) {
            return;
        }
        job.steps.clear();
        for (String name : names) {
            if (name == null || name.trim().isEmpty()) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            row.put("name", name.trim());
            row.put("elapsed_sec", 0L);
            row.put("status", "pending");
            job.steps.add(row);
        }
    }

    /** 生成产销正式路径的完整步骤预告（含数据版专有步）。 */
    public static void planExportFinalSteps(boolean dataMode) {
        List<String> names = new ArrayList<String>();
        names.add("月集成适配");
        names.add("集成写表");
        names.add("构建数据集");
        names.add("写入各厂别产销 Sheet");
        names.add("补齐厂别表");
        names.add("分厂套周公式按宏写入");
        names.add("项目瓶颈物料改为 SUM 分厂");
        names.add("裁剪最终工作簿 Sheet");
        names.add("项目/集团汇总标签色 + 项目隐藏1-12行并冻结表头");
        names.add("项目信息套内对齐");
        if (dataMode) {
            names.add("数据版：厂别表公式算值并固化为数值（汇总与集团汇总保留公式）");
        }
        names.add("厂别月强制 SUM（跳过 5001；不改 Total）");
        names.add("PMC与产能周格留空，项目废弃公式清掉");
        names.add("分厂瓶颈>DP 条件格式（Excel 实时，无容差）");
        names.add("输出 xlsx 文件");
        names.add("按项目信息增量对齐");
        names.add("保存结果");
        planSteps(names);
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
        long now = System.currentTimeMillis();
        String want = step.trim();
        int hit = indexOfPlannedStep(job, want);
        if (hit >= 0) {
            Map<String, Object> target = job.steps.get(hit);
            if ("running".equals(String.valueOf(target.get("status")))
                    && want.equals(String.valueOf(target.get("name")))) {
                return;
            }
            finishRunningBefore(job, hit, now);
            // 预告名可能是「补齐厂别表」，实际带厂号时用实名展示
            target.put("name", want);
            target.put("elapsed_sec", 0L);
            target.put("status", "running");
            job.step = want;
            job.stepAtMs = now;
            return;
        }
        // 未预告的步骤：仍追加（兼容其它入口），但正式生成应尽量走 planSteps
        finishRunningBefore(job, job.steps.size(), now);
        Map<String, Object> row = new LinkedHashMap<String, Object>();
        row.put("name", want);
        row.put("elapsed_sec", 0L);
        row.put("status", "running");
        job.steps.add(row);
        job.step = want;
        job.stepAtMs = now;
    }

    private static void finishRunningBefore(Job job, int beforeIndex, long now) {
        for (int i = 0; i < job.steps.size() && i < beforeIndex; i++) {
            Map<String, Object> row = job.steps.get(i);
            if ("running".equals(String.valueOf(row.get("status")))) {
                row.put("elapsed_sec", Math.max(0L, (now - job.stepAtMs) / 1000L));
                row.put("status", "done");
            }
        }
        // 跳到更后的预告步时，中间仍 pending 的标成已跳过（未执行）
        for (int i = 0; i < beforeIndex; i++) {
            Map<String, Object> row = job.steps.get(i);
            if ("pending".equals(String.valueOf(row.get("status")))) {
                row.put("status", "pending");
            }
        }
    }

    /** 精确名，或「补齐厂别表…」对上预告「补齐厂别表」。 */
    private static int indexOfPlannedStep(Job job, String step) {
        for (int i = 0; i < job.steps.size(); i++) {
            String name = String.valueOf(job.steps.get(i).get("name"));
            if (step.equals(name)) {
                return i;
            }
        }
        if (step.startsWith("补齐厂别表")) {
            for (int i = 0; i < job.steps.size(); i++) {
                String name = String.valueOf(job.steps.get(i).get("name"));
                if ("补齐厂别表".equals(name) || name.startsWith("补齐厂别表")) {
                    return i;
                }
            }
        }
        return -1;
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
        List<Map<String, Object>> stepsOut = new ArrayList<>();
        for (Map<String, Object> s : job.steps) {
            Map<String, Object> m = new LinkedHashMap<>(s);
            if ("running".equals(m.get("status"))) {
                m.put("elapsed_sec", Math.max(0L, (nowMs - job.stepAtMs) / 1000L));
            }
            stepsOut.add(m);
        }
        row.put("steps", stepsOut);
        row.put("period", job.period.isEmpty() ? null : job.period);
        row.put("sheet_name", job.period.isEmpty() ? null : job.period);
        row.put("kind", job.kind);
        row.put("mode", job.mode.isEmpty() ? null : job.mode);
        if (KIND_ROLLUP.equals(job.kind)) {
            boolean data = "data".equalsIgnoreCase(job.mode);
            row.put("mode_label", "产销汇总·生成中");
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
