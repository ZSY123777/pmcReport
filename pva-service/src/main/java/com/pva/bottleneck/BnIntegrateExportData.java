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
        return loadParallel(jdbc, uploadUser);
    }

    public static BnIntegrateExportData assemble(BnExportContext ctx, BnIntegrateValues values,
                                                 BnDemandSummaryValues demandSummary,
                                                 BnPeriodQtyValues periodQty, BnSheetExtraStore extras) {
        return new BnIntegrateExportData(ctx, values, demandSummary, periodQty, extras);
    }

    /** 单测 / 非全量导出：并行预取（不含 9 张源表 raw 复用）。 */
    public static BnIntegrateExportData loadParallel(JdbcTemplate jdbc, String uploadUser) {
        if (jdbc.getDataSource() == null) {
            return new BnIntegrateExportData(
                    BnExportContext.load(jdbc, uploadUser),
                    BnIntegrateValues.load(jdbc, uploadUser),
                    BnDemandSummaryValues.load(jdbc, uploadUser),
                    BnPeriodQtyValues.load(jdbc, uploadUser),
                    BnSheetExtraStore.load(jdbc, uploadUser));
        }
        CompletableFuture<BnExportContext> ctxFuture =
                BnExportPrefetch.supplyAsync(() -> BnExportContext.load(jdbc, uploadUser));
        CompletableFuture<BnIntegrateValues> valuesFuture =
                BnExportPrefetch.supplyAsync(() -> BnIntegrateValues.load(jdbc, uploadUser));
        CompletableFuture<BnDemandSummaryValues> demandFuture =
                BnExportPrefetch.supplyAsync(() -> BnDemandSummaryValues.load(jdbc, uploadUser));
        CompletableFuture<BnPeriodQtyValues> periodFuture =
                BnExportPrefetch.supplyAsync(() -> BnPeriodQtyValues.load(jdbc, uploadUser));
        CompletableFuture<BnSheetExtraStore> extrasFuture =
                BnExportPrefetch.supplyAsync(() -> BnSheetExtraStore.load(jdbc, uploadUser));
        CompletableFuture.allOf(ctxFuture, valuesFuture, demandFuture, periodFuture, extrasFuture)
                .orTimeout(600, java.util.concurrent.TimeUnit.SECONDS).join();
        return new BnIntegrateExportData(
                ctxFuture.join(), valuesFuture.join(), demandFuture.join(), periodFuture.join(),
                extrasFuture.join());
    }
}
