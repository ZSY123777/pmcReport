package com.poi.feishu;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * 预算表定时飞书通知任务。
 * 调度由 {@link com.poi.schedule.ScheduledTaskSchedulerService} 接管（页面启停，不再用 yml enabled 决定 Bean 是否存在）。
 */
@Slf4j
@Component
public class BudgetNotifyJob {

    @Autowired
    private BudgetNotifyService budgetNotifyService;

    public void sendBudgetDigestOnSchedule() {
        log.info("开始执行预算飞书定时通知");
        budgetNotifyService.sendDigest();
    }
}
