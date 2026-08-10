package com.poi.modelprodsales;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 生成产销表互斥：同进程内同时只允许一人跑月集成 / 生成产销表。
 * <p>拿不到锁时立即失败（不排队），提示当前占用者。状态可查询供前端展示。</p>
 */
public final class ModelProdSalesFinalGenerateGuard {

    private static final Semaphore LOCK = new Semaphore(1);
    private static volatile String holderUsername;
    private static volatile long startedAtEpochMs;

    private ModelProdSalesFinalGenerateGuard() {
    }

    /**
     * 尝试进入互斥区；调用方须在 finally / try-with-resources 中关闭以释放。
     *
     * @throws IllegalStateException 已有其他人在生成
     */
    public static AutoCloseable tryEnter(String username) {
        if (!LOCK.tryAcquire()) {
            throw new IllegalStateException(busyMessage());
        }
        holderUsername = username == null ? "" : username.trim();
        startedAtEpochMs = System.currentTimeMillis();
        AtomicBoolean released = new AtomicBoolean(false);
        return () -> {
            if (released.compareAndSet(false, true)) {
                holderUsername = null;
                startedAtEpochMs = 0L;
                LOCK.release();
            }
        };
    }

    /** 供前端轮询：是否占用、占用用户、已开始多久。 */
    public static Map<String, Object> snapshot() {
        Map<String, Object> out = new LinkedHashMap<>();
        boolean busy = LOCK.availablePermits() == 0;
        String who = holderUsername;
        long started = startedAtEpochMs;
        out.put("busy", busy);
        out.put("holder_username", busy && who != null && !who.isBlank() ? who : null);
        out.put("started_at_epoch_ms", busy && started > 0 ? started : null);
        out.put("elapsed_sec", busy && started > 0
                ? Math.max(0L, (System.currentTimeMillis() - started) / 1000L)
                : null);
        out.put("message", busy ? busyMessage() : "当前无人生成产销表");
        return out;
    }

    static String busyMessage() {
        String who = holderUsername;
        if (who == null || who.isBlank()) {
            return "当前已有用户正在生成产销表，请稍后再试";
        }
        return "当前已有用户「" + who + "」正在生成产销表，请稍后再试";
    }

    static boolean isHeld() {
        return LOCK.availablePermits() == 0;
    }

    static String holder() {
        return holderUsername;
    }
}
