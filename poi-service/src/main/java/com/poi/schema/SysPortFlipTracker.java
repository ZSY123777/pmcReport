package com.poi.schema;

import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 端口/组件存活翻转与重启推断（进程内计数，poi 重启后清零）。
 */
@Component
public class SysPortFlipTracker {

    private final ConcurrentHashMap<String, Boolean> lastOk = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AtomicInteger> recoveries = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, AtomicInteger> downs = new ConcurrentHashMap<>();
    private final AtomicLong lastPoiUptimeMs = new AtomicLong(-1L);
    private final AtomicInteger poiRestartInferred = new AtomicInteger(0);

    public void observe(String name, boolean ok) {
        Boolean prev = lastOk.put(name, ok);
        if (prev == null) return;
        if (prev && !ok) {
            downs.computeIfAbsent(name, k -> new AtomicInteger()).incrementAndGet();
        } else if (!prev && ok) {
            recoveries.computeIfAbsent(name, k -> new AtomicInteger()).incrementAndGet();
        }
    }

    /** uptime 明显回落视为进程重启 */
    public void observePoiUptime(long uptimeMs) {
        long prev = lastPoiUptimeMs.getAndSet(uptimeMs);
        if (prev > 30_000L && uptimeMs >= 0 && uptimeMs + 5_000L < prev) {
            poiRestartInferred.incrementAndGet();
        }
    }

    public Map<String, Object> snapshot(int poiPort, int agentPort, int executorPort,
                                        boolean poiOk, boolean agentOk, boolean executorOk) {
        observe("poi", poiOk);
        observe("agent", agentOk);
        observe("executor", executorOk);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", poiOk);
        out.put("poi", portRow(poiPort, poiOk, "poi"));
        out.put("agent", portRow(agentPort, agentOk, "agent"));
        out.put("executor", portRow(executorPort, executorOk, "executor"));
        out.put("poiRestartInferred", poiRestartInferred.get());
        int recoverSum = sum(recoveries);
        int downSum = sum(downs);
        out.put("recoveryCount", recoverSum);
        out.put("downCount", downSum);
        out.put("warn", !poiOk || !agentOk || !executorOk);
        return out;
    }

    private Map<String, Object> portRow(int port, boolean ok, String name) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("port", port);
        m.put("ok", ok);
        m.put("downs", downs.getOrDefault(name, new AtomicInteger()).get());
        m.put("recoveries", recoveries.getOrDefault(name, new AtomicInteger()).get());
        return m;
    }

    private static int sum(ConcurrentHashMap<String, AtomicInteger> map) {
        int s = 0;
        for (AtomicInteger v : map.values()) s += v.get();
        return s;
    }
}
