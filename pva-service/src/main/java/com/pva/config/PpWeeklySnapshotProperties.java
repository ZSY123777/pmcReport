package com.pva.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "pva.pp-weekly-snapshot")
public class PpWeeklySnapshotProperties {

    /** 是否启用周一自动快照 */
    private boolean enabled = true;

    /** Cron，默认每周一 03:00（Asia/Shanghai） */
    private String cron = "0 0 3 * * MON";

    /** 写入 UploadUser / 日志标识 */
    private String actor = "pp-weekly-snapshot";

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public String getCron() {
        return cron;
    }

    public void setCron(String cron) {
        this.cron = cron;
    }

    public String getActor() {
        return actor == null ? "pp-weekly-snapshot" : actor.trim();
    }

    public void setActor(String actor) {
        this.actor = actor;
    }
}
