package com.poi.feishu;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 预算表定时飞书通知任务
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "feishu.notify.budget", name = "enabled", havingValue = "true")
public class BudgetNotifyJob {

    @Autowired
    private BudgetNotifyService budgetNotifyService;

    @Scheduled(cron = "${feishu.notify.budget.cron:0 0 9 * * MON-FRI}")
    public void sendBudgetDigestOnSchedule() {
        log.info("开始执行预算飞书定时通知");
        budgetNotifyService.sendDigest();
    }
}
