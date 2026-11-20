package com.pva.bottleneck;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;
import java.util.function.Supplier;

/** 瓶颈导出 DB 预取：专用线程池，避免与 {@code ForkJoinPool.commonPool()} 争用。 */
final class BnExportPrefetch {

    private static final AtomicInteger SEQ = new AtomicInteger();

    static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(8, new ThreadFactory() {
        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "bn-export-prefetch-" + SEQ.incrementAndGet());
            t.setDaemon(true);
            return t;
        }
    });

    /**
     * 叶子查询池：仅承接「顶层预取任务内部」再扇出的独立 SQL。
     * <p>两级池的目的：顶层 8 + 叶子 12 = 20，正好不超过 Druid {@code max-active: 20}。</p>
     */
    static final ExecutorService LEAF_EXECUTOR = Executors.newFixedThreadPool(12, new ThreadFactory() {
        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "bn-export-leaf-" + SEQ.incrementAndGet());
            t.setDaemon(true);
            return t;
        }
    });

    private static final ThreadLocal<Boolean> SYNC = ThreadLocal.withInitial(() -> Boolean.FALSE);
    /**
     * 当前线程的预取嵌套深度（0 = 请求线程）。
     * <p>预取是嵌套的：{@code BottleneckStyledExporter} → {@code BnExportContext.load} →
     * {@code loadBounds}，父任务 {@code join()} 子任务。若子任务仍投回同一个固定线程池，
     * 池满后所有线程都在「等自己的子任务」→ 导出无限转圈（日志表现为
     * {@code integratePrefetchWait} 数百秒、最终 604s 超时）。</p>
     * <p>因此按深度分流：<b>0 → EXECUTOR（顶层并行）、1 → LEAF_EXECUTOR（叶子并行）、
     * ≥2 → 当前线程同步执行</b>。这样任意嵌套深度都不会出现「等线程」的环。</p>
     */
    private static final ThreadLocal<Integer> DEPTH = ThreadLocal.withInitial(() -> 0);

    /** 单测 stub {@link JdbcTemplate} 无 DataSource，预取须在调用线程同步执行。 */
    static void setSyncPrefetch(boolean sync) {
        SYNC.set(sync);
    }

    private static boolean runInline() {
        return Boolean.TRUE.equals(SYNC.get()) || DEPTH.get() >= 2;
    }

    static <U> CompletableFuture<U> supplyAsync(Supplier<U> supplier) {
        if (runInline()) {
            return CompletableFuture.completedFuture(supplier.get());
        }
        return CompletableFuture.supplyAsync(guard(supplier), poolForCurrentDepth());
    }

    /**
     * 依赖串联：在 {@code dep} 完成后计算 {@code fn}。
     * <p>同步预取模式（单测 stub / 深度 ≥2）下直接在当前线程串联，不强投线程池；
     * 否则交给叶子池并累加深度，避免「池内任务 join 另一池任务」形成等待环。</p>
     */
    static <T, U> CompletableFuture<U> thenApplyAfter(CompletableFuture<T> dep, Function<T, U> fn) {
        if (runInline()) {
            return dep.thenApply(fn);
        }
        // 深度固定为 1：与 dep 的创建者同级，回调内部再扇出的 SELECT 才会继续并行（走 LEAF），
        // 且它们自身是深度 2 → 同步执行，不可能形成等待环。
        return dep.thenApplyAsync(v -> atDepth(1, () -> fn.apply(v)), LEAF_EXECUTOR);
    }

    /**
     * 在指定嵌套深度上执行回调。
     * <p>池线程拿到的 ThreadLocal 是空白的（深度 0），若不显式设定，
     * 回调里的子任务会被误判为「顶层」而投回 {@link #EXECUTOR}，
     * 当该池线程全被父任务占满时会重新形成等待环。</p>
     */
    static <U> U atDepth(int depth, Supplier<U> body) {
        int prev = DEPTH.get();
        DEPTH.set(depth);
        try {
            return body.get();
        } finally {
            DEPTH.set(prev);
        }
    }

    /** 包装任务：执行期间把嵌套深度 +1，结束后还原（保证子任务永不再投递到同一池）。 */
    private static <U> Supplier<U> guard(Supplier<U> supplier) {
        return () -> {
            int depth = DEPTH.get() + 1;
            DEPTH.set(depth);
            try {
                return supplier.get();
            } finally {
                DEPTH.set(depth - 1);
            }
        };
    }

    private static Runnable guard(Runnable task) {
        return () -> {
            int depth = DEPTH.get() + 1;
            DEPTH.set(depth);
            try {
                task.run();
            } finally {
                DEPTH.set(depth - 1);
            }
        };
    }

    private static ExecutorService poolForCurrentDepth() {
        return DEPTH.get() == 0 ? EXECUTOR : LEAF_EXECUTOR;
    }

    static CompletableFuture<Void> runAsync(Runnable task) {
        if (runInline()) {
            task.run();
            return CompletableFuture.completedFuture(null);
        }
        return CompletableFuture.runAsync(guard(task), poolForCurrentDepth());
    }

    private BnExportPrefetch() {
    }
}
