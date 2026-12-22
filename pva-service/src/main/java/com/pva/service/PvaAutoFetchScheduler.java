package com.pva.service;

import com.pva.config.PvaAutoFetchProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** 自动抓取只在正式环境跑。 */
@Component
@Profile("prod")
public class PvaAutoFetchScheduler {

    private static final Logger log = LoggerFactory.getLogger(PvaAutoFetchScheduler.class);

    private final PvaAutoFetchProperties properties;
    private final PvaAutoFetchService autoFetchService;

    public PvaAutoFetchScheduler(PvaAutoFetchProperties properties, PvaAutoFetchService autoFetchService) {
        this.properties = properties;
        this.autoFetchService = autoFetchService;
    }

    @Scheduled(cron = "${pva.auto-fetch.cron:0 30 8 * * MON-FRI}")
    public void scheduledFetch() {
        if (!properties.isEnabled()) {
            return;
        }
        log.info("PVA auto-fetch scheduled run start");
        autoFetchService.runScheduledAll();
        log.info("PVA auto-fetch scheduled run finished");
    }
}
