package com.pva.bottleneck;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.concurrent.CompletableFuture;

/** 瓶颈汇总/机种 Sheet 导出所需数据（并行预取）。 */
public final class BnIntegrateExportData {

    public final BnExportContext ctx;
    public final BnIntegrateValues values;
    public final BnDemandSummaryValues demandSummary;
    public final BnPeriodQtyValues periodQty;
    public final BnSheetExtraStore extras;

    private BnIntegrateExportData(BnExportContext ctx, BnIntegrateValues values,
                                  BnDemandSummaryValues demandSummary, BnPeriodQtyValues periodQty,
                                  BnSheetExtraStore extras) {
        this.ctx = ctx;
        this.values = values;
        this.demandSummary = demandSummary;
        this.periodQty = periodQty;
        this.extras = extras;
    }

    public static BnIntegrateExportData load(JdbcTemplate jdbc, String uploadUser) {
        CompletableFuture<BnExportContext> ctxFuture =
                CompletableFuture.supplyAsync(() -> BnExportContext.load(jdbc, uploadUser));
        CompletableFuture<BnIntegrateValues> valuesFuture =
                CompletableFuture.supplyAsync(() -> BnIntegrateValues.load(jdbc, uploadUser));
        CompletableFuture<BnDemandSummaryValues> demandFuture =
                CompletableFuture.supplyAsync(() -> BnDemandSummaryValues.load(jdbc));
        CompletableFuture<BnPeriodQtyValues> periodFuture =
                CompletableFuture.supplyAsync(() -> BnPeriodQtyValues.load(jdbc, uploadUser));
        CompletableFuture<BnSheetExtraStore> extrasFuture =
                CompletableFuture.supplyAsync(() -> BnSheetExtraStore.load(jdbc, uploadUser));
        CompletableFuture.allOf(ctxFuture, valuesFuture, demandFuture, periodFuture, extrasFuture).join();
        return new BnIntegrateExportData(
                ctxFuture.join(), valuesFuture.join(), demandFuture.join(), periodFuture.join(), extrasFuture.join());
    }
}
