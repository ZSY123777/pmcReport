package com.pva.bottleneck;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/** 瓶颈导出 DB 预取：专用线程池，避免与 {@code ForkJoinPool.commonPool()} 争用。 */
final class BnExportPrefetch {

    private static final AtomicInteger SEQ = new AtomicInteger();

    static final ExecutorService EXECUTOR = Executors.newFixedThreadPool(24, new ThreadFactory() {
        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "bn-export-prefetch-" + SEQ.incrementAndGet());
            t.setDaemon(true);
            return t;
        }
    });

    private static final ThreadLocal<Boolean> SYNC = ThreadLocal.withInitial(() -> Boolean.FALSE);

    /** 单测 stub {@link JdbcTemplate} 无 DataSource，预取须在调用线程同步执行。 */
    static void setSyncPrefetch(boolean sync) {
        SYNC.set(sync);
    }

    static <U> CompletableFuture<U> supplyAsync(Supplier<U> supplier) {
        if (Boolean.TRUE.equals(SYNC.get())) {
            return CompletableFuture.completedFuture(supplier.get());
        }
        return CompletableFuture.supplyAsync(supplier, EXECUTOR);
    }

    static CompletableFuture<Void> runAsync(Runnable task) {
        if (Boolean.TRUE.equals(SYNC.get())) {
            task.run();
            return CompletableFuture.completedFuture(null);
        }
        return CompletableFuture.runAsync(task, EXECUTOR);
    }

    private BnExportPrefetch() {
    }
}
