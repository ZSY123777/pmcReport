package com.poi.schema;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 日志水位治理：热表保留近期数据，超过阈值天数迁入 *_archive。
 */
@Data
@Component
@ConfigurationProperties(prefix = "log-watermark")
public class LogWaterMarkProperties {

    /** 总开关 */
    private boolean enabled = true;

    /** 定时 cron，默认每天 03:20 */
    private String cron = "0 20 3 * * ?";

    /** 每轮每个表最多迁移多少行（避免长锁） */
    private int batchSize = 2000;

    /** 单表单次任务最多跑几批 */
    private int maxBatchesPerTable = 50;

    /** 热表保留天数，超过则归档；默认 30（一个月） */
    private int archiveDays = 30;

    private TableFlag bizAudit = TableFlag.on();
    private TableFlag exceptions = TableFlag.on();
    private TableFlag schemaPatches = TableFlag.on();
    private TableFlag feishuOutbox = TableFlag.on();

    @Data
    public static class TableFlag {
        /** 是否参与归档 */
        private boolean enabled = true;

        public static TableFlag on() {
            return new TableFlag();
        }
    }
}
