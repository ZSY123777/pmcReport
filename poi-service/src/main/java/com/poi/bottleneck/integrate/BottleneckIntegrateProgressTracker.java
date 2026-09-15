package com.poi.bottleneck.integrate;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 瓶颈集成实时进度（内存态，供前端轮询）。与 {@link BottleneckIntegrateOpLog} 步骤同步更新。
 * 按 jobId 隔离，支持多路并行集成互不覆盖。
 */
public final class BottleneckIntegrateProgressTracker {

    private static final ConcurrentHashMap<String, Snapshot> JOBS = new ConcurrentHashMap<>();
    private static final ThreadLocal<String> CURRENT_JOB = new ThreadLocal<>();
    private static final long FINISHED_TTL_MS = 30 * 60 * 1000L;

    private BottleneckIntegrateProgressTracker() {
    }

    public static String begin(String mode) {
        return begin(mode, null);
    }

    public static String begin(String mode, String jobId) {
        String id = jobId == null || jobId.isBlank() ? UUID.randomUUID().toString() : jobId.trim();
        CURRENT_JOB.set(id);
        JOBS.put(id, Snapshot.running(id, mode, 1, "已进入后端，正在解析与校验源数据…"));
        pruneFinished();
        return id;
    }

    public static void bind(String jobId) {
        if (jobId != null && !jobId.isBlank()) {
            CURRENT_JOB.set(jobId.trim());
        }
    }

    public static void unbind() {
        CURRENT_JOB.remove();
    }

    public static void onStep(String stepName, String detail) {
        int uiStep = mapUiStep(stepName, detail);
        String text = buildStatusText(stepName, detail);
        String id = CURRENT_JOB.get();
        if (id == null) {
            return;
        }
        JOBS.computeIfPresent(id, (k, cur) -> {
            if (!cur.running) {
                return cur;
            }
            int nextStep = Math.max(cur.stepIndex, uiStep);
            return Snapshot.running(cur.jobId, cur.mode, nextStep, text);
        });
    }

    public static void end(boolean ok, String detail) {
        String id = CURRENT_JOB.get();
        if (id == null) {
            return;
        }
        JOBS.computeIfPresent(id, (k, cur) -> {
            if (!cur.running) {
                return cur;
            }
            if (ok) {
                return Snapshot.done(cur.jobId, cur.mode, detail);
            }
            return Snapshot.failed(cur.jobId, cur.mode, cur.stepIndex, detail);
        });
    }

    public static void reset() {
        JOBS.clear();
        CURRENT_JOB.remove();
    }

    public static Snapshot snapshot() {
        return snapshot(CURRENT_JOB.get());
    }

    public static Snapshot snapshot(String jobId) {
        if (jobId == null || jobId.isBlank()) {
            String current = CURRENT_JOB.get();
            if (current == null) {
                return Snapshot.idle();
            }
            Snapshot s = JOBS.get(current);
            return s == null ? Snapshot.idle() : s;
        }
        Snapshot s = JOBS.get(jobId.trim());
        return s == null ? Snapshot.idle() : s;
    }

    private static void pruneFinished() {
        long now = System.currentTimeMillis();
        Iterator<Map.Entry<String, Snapshot>> it = JOBS.entrySet().iterator();
        while (it.hasNext()) {
            Snapshot s = it.next().getValue();
            if (s.finished && now - s.updatedAt > FINISHED_TTL_MS) {
                it.remove();
            }
        }
    }

    static int mapUiStep(String stepName, String detail) {
        if (stepName == null || stepName.isEmpty()) {
            return 1;
        }
        switch (stepName) {
            case "Cache":
            case "源表预读":
                return 2;
            case "output":
            case "write":
            case "周表头":
            case "样式":
                return 3;
            case "数据量":
            case "落盘":
            case "完成":
                return 4;
            case "解析":
            case "版式":
            case "用户端":
            case "bom":
            case "列映射":
            case "表头行":
            case "块标签":
            case "init":
            default:
                return 1;
        }
    }

    private static String buildStatusText(String stepName, String detail) {
        String d = detail == null ? "" : detail.trim();
        if (d.isEmpty()) {
            return defaultLabel(stepName);
        }
        if ("output".equals(stepName) && d.contains("开始机型")) {
            return d;
        }
        if ("output".equals(stepName) && d.contains("机型完成")) {
            return d;
        }
        if ("write".equals(stepName) && (d.contains("块进度") || d.contains("制程完成"))) {
            return d;
        }
        if ("落盘".equals(stepName)) {
            return d.contains("完成") ? "正在落盘与下载…" : d;
        }
        if ("Cache".equals(stepName)) {
            return "正在构建中间层（L1Meta 缓存）…";
        }
        if ("源表预读".equals(stepName)) {
            return "正在预读源表索引…";
        }
        if ("init".equals(stepName) && d.contains("可集成机种")) {
            return d;
        }
        if ("解析".equals(stepName)) {
            return "正在解析源 Sheet…";
        }
        if ("列映射".equals(stepName) || "表头行".equals(stepName) || "块标签".equals(stepName)) {
            return "正在解析列映射与表头…";
        }
        if ("版式".equals(stepName) || "用户端".equals(stepName)) {
            return "正在校验版式与用户端绑定…";
        }
        if ("bom".equals(stepName)) {
            return "正在预处理 BOM 替代组…";
        }
        return d.length() > 120 ? d.substring(0, 120) + "…" : d;
    }

    private static String defaultLabel(String stepName) {
        switch (stepName) {
            case "Cache":
                return "正在构建中间层…";
            case "源表预读":
                return "正在预读源表…";
            case "output":
            case "write":
                return "正在按机型生成输出表…";
            case "落盘":
                return "正在落盘与下载…";
            default:
                return "正在处理…";
        }
    }

    public static final class Snapshot {
        private final String jobId;
        private final boolean running;
        private final boolean finished;
        private final boolean success;
        private final String mode;
        private final int stepIndex;
        private final String statusText;
        private final long updatedAt;

        private Snapshot(String jobId, boolean running, boolean finished, boolean success,
                         String mode, int stepIndex, String statusText, long updatedAt) {
            this.jobId = jobId == null ? "" : jobId;
            this.running = running;
            this.finished = finished;
            this.success = success;
            this.mode = mode == null ? "" : mode;
            this.stepIndex = stepIndex;
            this.statusText = statusText == null ? "" : statusText;
            this.updatedAt = updatedAt;
        }

        static Snapshot idle() {
            return new Snapshot("", false, false, false, "", 0, "", System.currentTimeMillis());
        }

        static Snapshot running(String jobId, String mode, int stepIndex, String statusText) {
            return new Snapshot(jobId, true, false, false, mode, stepIndex, statusText, System.currentTimeMillis());
        }

        static Snapshot done(String jobId, String mode, String statusText) {
            return new Snapshot(jobId, false, true, true, mode, 5, statusText, System.currentTimeMillis());
        }

        static Snapshot failed(String jobId, String mode, int stepIndex, String statusText) {
            return new Snapshot(jobId, false, true, false, mode, stepIndex, statusText, System.currentTimeMillis());
        }

        public boolean isRunning() {
            return running;
        }

        public boolean isFinished() {
            return finished;
        }

        public boolean isSuccess() {
            return success;
        }

        public String getMode() {
            return mode;
        }

        public int getStepIndex() {
            return stepIndex;
        }

        public String getStatusText() {
            return statusText;
        }

        public long getUpdatedAt() {
            return updatedAt;
        }

        public Map<String, Object> toMap() {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("job_id", jobId);
            m.put("running", running);
            m.put("finished", finished);
            m.put("success", success);
            m.put("mode", mode);
            m.put("step_index", stepIndex);
            m.put("status_text", statusText);
            m.put("updated_at", updatedAt);
            return m;
        }
    }
}
