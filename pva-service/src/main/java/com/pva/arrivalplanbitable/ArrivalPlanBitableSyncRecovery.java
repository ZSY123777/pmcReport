package com.pva.arrivalplanbitable;

import com.pva.feishu.FeishuOpenApiRetry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import javax.annotation.PreDestroy;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 定时同步遇飞书限流时：延迟补跑，避免 8 点一次失败就整天用旧数据。
 * 仅 prod；08:00 全部补跑仍失败才发群失败通知。
 */
@Component
@Profile("prod")
public class ArrivalPlanBitableSyncRecovery {

    private static final Logger log = LoggerFactory.getLogger(ArrivalPlanBitableSyncRecovery.class);
    /** 相对首次失败：3 分钟、再 10 分钟各补一次 */
    private static final int[] DELAY_MINUTES = {3, 10};

    private final ArrivalPlanBitableSyncService syncService;
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "arrival-bitable-sync-recovery");
        t.setDaemon(true);
        return t;
    });
    private final ConcurrentHashMap<String, AtomicInteger> retryIndex = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ScheduledFuture<?>> pending = new ConcurrentHashMap<>();

    public ArrivalPlanBitableSyncRecovery(ArrivalPlanBitableSyncService syncService) {
        this.syncService = syncService;
    }

    /**
     * @return true 表示已安排补跑，调用方应暂缓群失败通知
     */
    public boolean scheduleIfEligible(String triggeredBy, String errorMessage) {
        if (!FeishuOpenApiRetry.isRetriableMessage(errorMessage)) {
            return false;
        }
        if (triggeredBy == null || !triggeredBy.startsWith("scheduler@")) {
            return false;
        }
        String slot = triggeredBy.substring("scheduler@".length());
        if (!slot.matches("\\d{2}:\\d{2}")) {
            return false;
        }
        cancelPending(slot);
        retryIndex.put(slot, new AtomicInteger(0));
        log.warn("到料计划飞书同步限流/可恢复失败，{} 分钟后补跑 slot={} err={}",
                DELAY_MINUTES[0], slot, shorten(errorMessage));
        scheduleAttempt(slot, 0);
        return true;
    }

    private void scheduleAttempt(String slot, int index) {
        if (index >= DELAY_MINUTES.length) {
            return;
        }
        long delayMin = index == 0
                ? DELAY_MINUTES[0]
                : (DELAY_MINUTES[index] - DELAY_MINUTES[index - 1]);
        ScheduledFuture<?> future = scheduler.schedule(
                () -> runAttempt(slot, index),
                delayMin,
                TimeUnit.MINUTES);
        pending.put(slot, future);
    }

    private void runAttempt(String slot, int index) {
        String label = "scheduler@" + slot + "-retry" + (index + 1);
        log.info("到料计划飞书同步补跑开始 {} (slot={})", label, slot);
        Map<String, Object> result = syncService.syncNow("schedule-retry", label);
        String status = String.valueOf(result.getOrDefault("status", ""));
        if ("OK".equalsIgnoreCase(status)) {
            log.info("到料计划飞书同步补跑成功 slot={} {}", slot, label);
            clearSlot(slot);
            return;
        }
        String msg = String.valueOf(result.getOrDefault("message", ""));
        log.warn("到料计划飞书同步补跑仍失败 slot={} {} msg={}", slot, label, shorten(msg));
        int next = index + 1;
        if (next < DELAY_MINUTES.length && FeishuOpenApiRetry.isRetriableMessage(msg)) {
            log.warn("到料计划飞书同步将再次补跑 slot={} (第 {} 次)", slot, next + 1);
            scheduleAttempt(slot, next);
            return;
        }
        if ("08:00".equals(slot)) {
            syncService.notifyMorningScheduleFailure(msg);
        }
        clearSlot(slot);
    }

    private void cancelPending(String slot) {
        ScheduledFuture<?> f = pending.remove(slot);
        if (f != null) {
            f.cancel(false);
        }
        retryIndex.remove(slot);
    }

    private void clearSlot(String slot) {
        pending.remove(slot);
        retryIndex.remove(slot);
    }

    private static String shorten(String s) {
        if (s == null) {
            return "";
        }
        return s.length() > 160 ? s.substring(0, 160) + "…" : s;
    }

    @PreDestroy
    void shutdown() {
        scheduler.shutdownNow();
    }
}