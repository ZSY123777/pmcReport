package com.poi.schema;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 运行监控阈值（HTTP / 慢 SQL / JVM 告警）。
 */
@Data
@Component
@ConfigurationProperties(prefix = "sys-monitor")
public class SysMonitorProperties {

    /** 慢 SQL 阈值（毫秒） */
    private long slowSqlMs = 2000L;

    /** JVM 堆占用告警阈值（%） */
    private double heapWarnPct = 85.0;

    /** 线程数告警阈值 */
    private int threadWarn = 300;

    /** HTTP 统计窗口（秒） */
    private int httpWindowSeconds = 60;
}
