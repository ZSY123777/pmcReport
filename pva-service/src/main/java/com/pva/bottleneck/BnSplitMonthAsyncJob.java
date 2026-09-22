package com.pva.bottleneck;

import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/** 拆月成周后台任务状态（按登录用户 mc 隔离）。 */
public final class BnSplitMonthAsyncJob {

    private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(new ThreadFactory() {
        private final AtomicInteger n = new AtomicInteger();

        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "bn-split-month-" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        }
    });

    private static final ConcurrentHashMap<String, State> JOBS = new ConcurrentHashMap<>();

    private BnSplitMonthAsyncJob() {
    }

    public static void submit(String jobKey, Callable<Map<String, Object>> work) {
        State running = new State("running", null, null, System.currentTimeMillis());
        State prev = JOBS.put(jobKey, running);
        if (prev != null && "running".equals(prev.status)) {
            throw new IllegalStateException("拆月任务进行中，请稍候再试");
        }
        EXECUTOR.execute(() -> {
            try {
                Map<String, Object> meta = work.call();
                markDone(jobKey, meta);
            } catch (Exception ex) {
                String msg = rootMessage(ex);
                JOBS.put(jobKey, new State("failed", null, msg, System.currentTimeMillis()));
            }
        });
    }

    public static void markDone(String jobKey, Map<String, Object> meta) {
        String summary = meta == null ? null : String.valueOf(meta.get("summary"));
        long started = JOBS.containsKey(jobKey) ? JOBS.get(jobKey).startedAt : System.currentTimeMillis();
        JOBS.put(jobKey, new State("done", summary, null, started));
    }

    public static State get(String jobKey) {
        State s = JOBS.get(jobKey);
        return s == null ? new State("idle", null, null, 0L) : s;
    }

    private static String rootMessage(Throwable ex) {
        Throwable cur = ex;
        String msg = "拆月失败";
        while (cur != null) {
            if (cur.getMessage() != null && !cur.getMessage().isEmpty()) {
                msg = cur.getMessage();
            }
            cur = cur.getCause();
        }
        return msg;
    }

    public static final class State {
        public final String status;
        public final String summary;
        public final String error;
        public final long startedAt;

        State(String status, String summary, String error, long startedAt) {
            this.status = status;
            this.summary = summary;
            this.error = error;
            this.startedAt = startedAt;
        }
    }
}
