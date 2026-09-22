package com.poi.feishu;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 飞书推送 Outbox 扫描：到期 pending + 租约过期的 sending。
 * 与入队后的「立即消费」互补，保证宕机/瞬时失败可恢复。
 */
@Slf4j
@Component
public class FeishuPushOutboxJob {

    @Autowired
    private FeishuPushOutboxService outboxService;

    /** 约每 20 秒扫一次 */
    @Scheduled(fixedDelay = 20000L, initialDelay = 12000L)
    public void scanOutbox() {
        try {
            int n = outboxService.consumeDue();
            if (n > 0) {
                log.info("飞书 outbox 本轮消费 {} 条", n);
            }
        } catch (Exception e) {
            log.warn("飞书 outbox 扫描任务异常: {}", e.getMessage());
        }
    }
}
