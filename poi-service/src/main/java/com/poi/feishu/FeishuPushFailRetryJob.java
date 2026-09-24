package com.poi.feishu;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 飞书推送失败队列（兼容旧 feishu_push_fail_log）+ Outbox 扫描由 FeishuPushOutboxJob 负责。
 * 本任务仅消化历史 fail_log，新业务已走 outbox。
 */
@Slf4j
@Component
public class FeishuPushFailRetryJob {

    @Autowired
    private FeishuPushFailService pushFailService;

    /** 约每 10 秒扫一次到期重试单（旧表） */
    @Scheduled(fixedDelay = 10000L, initialDelay = 15000L)
    public void consumeRetries() {
        try {
            int n = pushFailService.consumeDueRetries();
            if (n > 0) {
                log.info("飞书推送失败重试(旧表)本轮处理 {} 条", n);
            }
        } catch (Exception e) {
            log.warn("飞书推送失败重试任务异常: {}", e.getMessage());
        }
    }
}
