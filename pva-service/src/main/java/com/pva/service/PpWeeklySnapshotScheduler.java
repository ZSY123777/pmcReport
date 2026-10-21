package com.pva.service;

import com.pva.config.PpWeeklySnapshotProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class PpWeeklySnapshotScheduler {

    private static final Logger log = LoggerFactory.getLogger(PpWeeklySnapshotScheduler.class);

    private final PpWeeklySnapshotProperties properties;
    private final PpWeeklySnapshotService snapshotService;

    public PpWeeklySnapshotScheduler(PpWeeklySnapshotProperties properties, PpWeeklySnapshotService snapshotService) {
        this.properties = properties;
        this.snapshotService = snapshotService;
    }

    @Scheduled(cron = "${pva.pp-weekly-snapshot.cron:0 0 3 * * MON}", zone = "Asia/Shanghai")
    public void scheduledSnapshot() {
        if (!properties.isEnabled()) {
            return;
        }
        log.info("pp weekly snapshot scheduled run start");
        try {
            snapshotService.runSnapshot(null);
        } catch (Exception e) {
            log.error("pp weekly snapshot scheduled run failed: {}", e.toString());
        }
        log.info("pp weekly snapshot scheduled run finished");
    }
}
