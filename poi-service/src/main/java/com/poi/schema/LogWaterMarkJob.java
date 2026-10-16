package com.poi.schema;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * 调度由 {@link com.poi.schedule.ScheduledTaskSchedulerService} 接管（可在定时任务页启停/改 cron）。
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "log-watermark", name = "enabled", havingValue = "true", matchIfMissing = true)
public class LogWaterMarkJob {

    @Autowired
    private LogWaterMarkService waterMarkService;

    public void run() {
        try {
            Map<String, Object> result = waterMarkService.archiveAll();
            log.info("日志水位归档完成: {}", result);
        } catch (Exception e) {
            log.warn("日志水位归档异常（不影响业务）: {}", e.getMessage());
        }
    }
}
