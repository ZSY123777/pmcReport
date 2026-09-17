package com.poi.feishu;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 飞书推送失败队列：到期后重复消费，间隔 1 分钟，最多 3 次。
 */
@Slf4j
@Component
public class FeishuPushFailRetryJob {

    @Autowired
    private FeishuPushFailService pushFailService;

    /** 约每 20 秒扫一次到期重试单 */
    @Scheduled(fixedDelay = 20000L, initialDelay = 15000L)
    public void consumeRetries() {
        try {
            int n = pushFailService.consumeDueRetries();
            if (n > 0) {
                log.info("飞书推送失败重试本轮处理 {} 条", n);
            }
        } catch (Exception e) {
            log.warn("飞书推送失败重试任务异常: {}", e.getMessage());
        }
    }
}
