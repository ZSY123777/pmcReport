package com.pva.arrivalplanbitable;

import com.pva.config.ArrivalPlanBitableProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 定时同步与群推送只在正式环境跑；本地 dev 与正式库、飞书群共用，休眠醒来会补跑并误推群。 */
@Component
@Profile("prod")
public class ArrivalPlanBitableSyncScheduler {

    private static final Logger log = LoggerFactory.getLogger(ArrivalPlanBitableSyncScheduler.class);

    private final ArrivalPlanBitableProperties properties;
    private final ArrivalPlanBitableSyncService syncService;

    public ArrivalPlanBitableSyncScheduler(
            ArrivalPlanBitableProperties properties,
            ArrivalPlanBitableSyncService syncService) {
        this.properties = properties;
        this.syncService = syncService;
    }

    @Scheduled(cron = "${pva.arrival-plan-bitable.cron-morning:0 0 8 * * ?}", zone = "Asia/Shanghai")
    public void syncAtEight() {
        runScheduled("08:00");
    }

    @Scheduled(cron = "${pva.arrival-plan-bitable.cron-noon:0 0 12 * * ?}", zone = "Asia/Shanghai")
    public void syncAtNoon() {
        runScheduled("12:00");
    }

    private void runScheduled(String label) {
        if (!properties.isEnabled() || !properties.isSchedulerEnabled()) {
            return;
        }
        log.info("到料计划飞书多维表格定时同步开始 slot={}", label);
        try {
            syncService.syncNow("schedule", "scheduler@" + label);
        } catch (Exception e) {
            log.error("到料计划飞书定时同步失败 slot={}: {}", label, e.toString());
        }
        log.info("到料计划飞书多维表格定时同步结束 slot={}", label);
    }
}