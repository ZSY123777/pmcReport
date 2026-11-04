package com.pva.config;

import com.pva.service.QuarterlyReportSummarySeeder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

/**
 * 启动时若库中无对应版本数据，则写入 PPT 样例六页（2026 四个季度末版本号）。
 */
@Component
@Order(200)
public class QuarterlyReportSeedRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(QuarterlyReportSeedRunner.class);

    private final QuarterlyReportSummarySeeder seeder;

    public QuarterlyReportSeedRunner(QuarterlyReportSummarySeeder seeder) {
        this.seeder = seeder;
    }

    @Override
    public void run(ApplicationArguments args) {
        try {
            int total = 0;
            total += seeder.seedQ1IfEmpty("202603");
            total += seeder.seedQ2IfEmpty("202606");
            total += seeder.seedIfEmpty("202609");
            total += seeder.seedIfEmpty("202612");
            if (total > 0) {
                log.info("Quarterly report PPT sample seeded: {} rows inserted/replaced", total);
            }
        } catch (Exception e) {
            log.warn("Quarterly report seed failed (check ProductGroup column / DB login): {}", e.toString());
        }
    }
}
