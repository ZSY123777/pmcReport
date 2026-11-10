package com.pva.service;

import org.springframework.stereotype.Component;

/**
 * 锁板后覆盖 SQL 与汇总查询不一致的页面：价值分布、OPO、原材料、成品&半成品。
 */
@Component
public class QuarterlyReportWorkbookSync {

    private final QuarterlyReportValueDistSync valueDistSync;
    private final QuarterlyReportOpoPageSync opoPageSync;
    private final QuarterlyReportStockPageSync stockPageSync;

    public QuarterlyReportWorkbookSync(
            QuarterlyReportValueDistSync valueDistSync,
            QuarterlyReportOpoPageSync opoPageSync,
            QuarterlyReportStockPageSync stockPageSync) {
        this.valueDistSync = valueDistSync;
        this.opoPageSync = opoPageSync;
        this.stockPageSync = stockPageSync;
    }

    public void syncAll(String versionNo) {
        String ver = versionNo == null ? "" : versionNo.trim();
        if (ver.length() != 6) {
            throw new IllegalArgumentException("versionNo 须为 YYYYMM");
        }
        valueDistSync.syncFromClassification(ver);
        opoPageSync.sync(ver);
        stockPageSync.syncRaw(ver);
        stockPageSync.syncFg(ver);
    }
}
