package com.pva.dataclean;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 数据清洗存档的每日过期清理。
 *
 * <p>默认每天 03:10（北京时间）跑一次，删掉超过保留期（默认 30 天）的文件，
 * 顺手清孤儿文件与中断上传留下的临时文件。为什么不「上传时顺带清」：
 * 清理时机和业务无关，固定低峰期扫描更容易排查（每天一条日志）。</p>
 *
 * <p>启动时也跑一次：机器可能停过几天，重启后先把欠的清理补上，
 * 不用等到第二天凌晨。</p>
 */
@Component
public class DataCleanRetentionScheduler {

    private static final Logger log = LoggerFactory.getLogger(DataCleanRetentionScheduler.class);

    private final DataCleanArchiveStore store;

    @Value("${pva.data-clean.scheduler-enabled:true}")
    private boolean enabled;

    public DataCleanRetentionScheduler(DataCleanArchiveStore store) {
        this.store = store;
    }

    /** 启动后补一次（机器停过几天时，不用等到第二天凌晨）。 */
    @javax.annotation.PostConstruct
    public void purgeOnStartup() {
        if (!enabled) {
            return;
        }
        try {
            int removed = store.purgeExpired();
            if (removed > 0) {
                log.info("数据清洗启动清理：删除 {} 份超期文件", removed);
            }
        } catch (Exception e) {
            // 启动时清理失败不能影响服务起来
            log.warn("数据清洗启动清理失败: {}", e.toString());
        }
    }

    /** 每天 03:10 清理超期文件。 */
    @Scheduled(cron = "${pva.data-clean.purge-cron:0 10 3 * * *}", zone = "Asia/Shanghai")
    public void scheduledPurge() {
        if (!enabled) {
            return;
        }
        try {
            int removed = store.purgeExpired();
            if (removed > 0) {
                log.info("数据清洗定时清理完成：删除 {} 份（保留 {} 天）",
                        removed, store.retentionDays());
            }
        } catch (Exception e) {
            log.error("数据清洗定时清理失败: {}", e.toString(), e);
        }
    }
}
