package com.poi.schema;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * HTTP 流量内存环形缓冲：RPS / 延迟分位 / 错误率 / 慢路径 Top。
 */
@Component
public class SysHttpTrafficMonitor {

    private static final int CAP = 4096;
    private static final int TOP_PATHS = 8;

    private final long[] ts = new long[CAP];
    private final int[] dur = new int[CAP];
    private final short[] code = new short[CAP];
    private final AtomicInteger seq = new AtomicInteger();
    private final AtomicLong totalRequests = new AtomicLong();
    private final ConcurrentHashMap<String, PathAgg> byPath = new ConcurrentHashMap<>();

    public void record(String path, int status, long durationMs) {
        int i = Math.floorMod(seq.getAndIncrement(), CAP);
        ts[i] = System.currentTimeMillis();
        dur[i] = (int) Math.min(Math.max(durationMs, 0L), Integer.MAX_VALUE);
        code[i] = (short) status;
        totalRequests.incrementAndGet();

        String key = normalizePath(path);
        PathAgg agg = byPath.computeIfAbsent(key, k -> new PathAgg());
        agg.count.increment();
        agg.sumMs.add(durationMs);
        if (durationMs > agg.maxMs.get()) {
            agg.maxMs.updateAndGet(prev -> Math.max(prev, durationMs));
        }
        if (status >= 500) {
            agg.err5xx.increment();
        } else if (status >= 400) {
            agg.err4xx.increment();
        }
        // 防止路径键无限膨胀
        if (byPath.size() > 400) {
            trimPaths();
        }
    }

    public Map<String, Object> snapshot(int windowSeconds) {
        int win = Math.max(10, Math.min(600, windowSeconds));
        long now = System.currentTimeMillis();
        long since = now - win * 1000L;

        int n = 0;
        int err4 = 0;
        int err5 = 0;
        int[] durs = new int[CAP];
        int written = (int) Math.min(totalRequests.get(), CAP);
        int start = seq.get();
        for (int k = 0; k < written; k++) {
            int i = Math.floorMod(start - 1 - k, CAP);
            long t = ts[i];
            if (t <= 0 || t < since) {
                continue;
            }
            durs[n++] = dur[i];
            short c = code[i];
            if (c >= 500) err5++;
            else if (c >= 400) err4++;
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("windowSeconds", win);
        out.put("totalLifetime", totalRequests.get());
        double rps = win > 0 ? Math.round((n * 10.0 / win)) / 10.0 : 0;
        out.put("rps", rps);
        out.put("requests", n);
        out.put("error4xx", err4);
        out.put("error5xx", err5);
        double errRate = n > 0 ? Math.round((err4 + err5) * 1000.0 / n) / 10.0 : 0;
        out.put("errorRatePct", errRate);
        out.put("p50Ms", percentile(durs, n, 0.50));
        out.put("p95Ms", percentile(durs, n, 0.95));
        out.put("p99Ms", percentile(durs, n, 0.99));
        out.put("maxMs", n > 0 ? Arrays.stream(durs, 0, n).max().orElse(0) : 0);
        out.put("topPaths", topPaths());
        // 告警：5xx 或 P95 过高
        List<String> alerts = new ArrayList<>();
        if (err5 > 0) alerts.add("5xx=" + err5);
        if (n >= 5 && percentile(durs, n, 0.95) >= 2000) alerts.add("p95>=2s");
        out.put("alerts", alerts);
        out.put("warn", !alerts.isEmpty());
        return out;
    }

    private List<Map<String, Object>> topPaths() {
        List<Map.Entry<String, PathAgg>> list = new ArrayList<>(byPath.entrySet());
        list.sort(Comparator.comparingLong((Map.Entry<String, PathAgg> e) -> e.getValue().sumMs.sum())
                .reversed());
        List<Map<String, Object>> top = new ArrayList<>();
        for (int i = 0; i < Math.min(TOP_PATHS, list.size()); i++) {
            Map.Entry<String, PathAgg> e = list.get(i);
            PathAgg a = e.getValue();
            long c = a.count.sum();
            if (c <= 0) continue;
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("path", e.getKey());
            row.put("count", c);
            row.put("avgMs", Math.round(a.sumMs.sum() * 10.0 / c) / 10.0);
            row.put("maxMs", a.maxMs.get());
            row.put("err5xx", a.err5xx.sum());
            top.add(row);
        }
        return top;
    }

    private void trimPaths() {
        List<Map.Entry<String, PathAgg>> list = new ArrayList<>(byPath.entrySet());
        list.sort(Comparator.comparingLong((Map.Entry<String, PathAgg> e) -> e.getValue().count.sum()));
        int remove = Math.max(0, list.size() - 200);
        for (int i = 0; i < remove; i++) {
            byPath.remove(list.get(i).getKey());
        }
    }

    private static Integer percentile(int[] durs, int n, double p) {
        if (n <= 0) return 0;
        int[] copy = Arrays.copyOf(durs, n);
        Arrays.sort(copy);
        int idx = (int) Math.ceil(p * n) - 1;
        if (idx < 0) idx = 0;
        if (idx >= n) idx = n - 1;
        return copy[idx];
    }

    private static String normalizePath(String path) {
        if (path == null || path.isEmpty()) return "/";
        String p = path;
        int q = p.indexOf('?');
        if (q >= 0) p = p.substring(0, q);
        // 压扁纯数字段，避免路径爆炸
        p = p.replaceAll("/\\d{2,}", "/{id}");
        if (p.length() > 120) p = p.substring(0, 120);
        return p;
    }

    private static final class PathAgg {
        final LongAdder count = new LongAdder();
        final LongAdder sumMs = new LongAdder();
        final LongAdder err4xx = new LongAdder();
        final LongAdder err5xx = new LongAdder();
        final AtomicLong maxMs = new AtomicLong(0);
    }
}
