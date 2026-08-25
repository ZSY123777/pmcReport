package com.poi.bottleneck.integrate;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.MemoryUsage;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 瓶颈集成堆内存诊断：关键节点打点，便于连续跑多轮后对比「结束后基线」是否抬升。
 * <p>
 * 日志关键字：{@code [瓶颈堆]}，可用 {@code Select-String "瓶颈堆"} 过滤。
 */
public final class BottleneckHeapDiag {

    private static final Logger LOG = LoggerFactory.getLogger(BottleneckHeapDiag.class);
    private static final AtomicLong SEQ = new AtomicLong();
    private static final ThreadLocal<Long> CURRENT_RUN = new ThreadLocal<>();
    private static final ThreadLocal<String> CURRENT_MODE = new ThreadLocal<>();

    private BottleneckHeapDiag() {
    }

    /** 开始一轮集成，返回 runId，后续打点带上同一 id。 */
    public static long begin(String mode, int inputBytes) {
        long runId = SEQ.incrementAndGet();
        CURRENT_RUN.set(runId);
        CURRENT_MODE.set(mode == null ? "?" : mode);
        log(runId, mode, "START", "inputBytes=" + inputBytes);
        return runId;
    }

    public static void mark(String phase) {
        Long runId = CURRENT_RUN.get();
        if (runId == null) {
            return;
        }
        log(runId, CURRENT_MODE.get(), phase, null);
    }

    public static void mark(String phase, String extra) {
        Long runId = CURRENT_RUN.get();
        if (runId == null) {
            return;
        }
        log(runId, CURRENT_MODE.get(), phase, extra);
    }

    public static void mark(long runId, String mode, String phase) {
        log(runId, mode, phase, null);
    }

    public static void mark(long runId, String mode, String phase, String extra) {
        log(runId, mode, phase, extra);
    }

    public static void end(long runId, String mode, boolean ok, String extra) {
        // 结束后再打一次「可选 GC 提示」前后对比：先打当前，再建议看下一轮 START 的基线
        log(runId, mode, ok ? "END_OK" : "END_FAIL", extra);
        tryHintGc(runId, mode);
        CURRENT_RUN.remove();
        CURRENT_MODE.remove();
    }

    /**
     * 仅诊断用：提示一次 System.gc()，便于观察「强制 GC 后基线」。
     * 生产默认关闭；启动加 {@code -Dbottleneck.heap.forceGc=true} 才启用。
     */
    private static void tryHintGc(long runId, String mode) {
        if (!Boolean.getBoolean("bottleneck.heap.forceGc")) {
            log(runId, mode, "AFTER_END", "forceGc=off（加 -Dbottleneck.heap.forceGc=true 可看 GC 后基线）");
            return;
        }
        log(runId, mode, "BEFORE_FORCE_GC", null);
        System.gc();
        try {
            Thread.sleep(200L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        log(runId, mode, "AFTER_FORCE_GC", null);
    }

    private static void log(long runId, String mode, String phase, String extra) {
        if (!LOG.isInfoEnabled()) {
            return;
        }
        Runtime rt = Runtime.getRuntime();
        long usedRt = rt.totalMemory() - rt.freeMemory();
        long totalRt = rt.totalMemory();
        long maxRt = rt.maxMemory();

        MemoryMXBean mx = ManagementFactory.getMemoryMXBean();
        MemoryUsage heap = mx.getHeapMemoryUsage();
        MemoryUsage nonHeap = mx.getNonHeapMemoryUsage();

        long gcCount = 0L;
        long gcTimeMs = 0L;
        List<GarbageCollectorMXBean> gcs = ManagementFactory.getGarbageCollectorMXBeans();
        for (GarbageCollectorMXBean gc : gcs) {
            long c = gc.getCollectionCount();
            if (c > 0) {
                gcCount += c;
            }
            long t = gc.getCollectionTime();
            if (t > 0) {
                gcTimeMs += t;
            }
        }

        String msg = String.format(Locale.ROOT,
                "[瓶颈堆] run=%d mode=%s phase=%-18s "
                        + "heapUsed=%s heapCommit=%s heapMax=%s "
                        + "rtUsed=%s rtTotal=%s rtMax=%s "
                        + "nonHeap=%s gcCount=%d gcTimeMs=%d%s",
                runId,
                mode == null ? "?" : mode,
                phase == null ? "?" : phase,
                mb(heap.getUsed()),
                mb(heap.getCommitted()),
                mb(heap.getMax()),
                mb(usedRt),
                mb(totalRt),
                mb(maxRt),
                mb(nonHeap.getUsed()),
                gcCount,
                gcTimeMs,
                extra == null || extra.isEmpty() ? "" : (" | " + extra));
        LOG.info(msg);
    }

    private static String mb(long bytes) {
        if (bytes < 0) {
            return "?";
        }
        return String.format(Locale.ROOT, "%.0fMB", bytes / (1024.0 * 1024.0));
    }
}
