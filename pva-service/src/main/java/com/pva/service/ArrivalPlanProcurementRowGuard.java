package com.pva.service;

/**
 * 采购侧新增行快检的入参工具。
 */
public final class ArrivalPlanProcurementRowGuard {

    private ArrivalPlanProcurementRowGuard() {
    }

    /** 个人缓存即为打开基线；还没有缓存时用总表。 */
    public static byte[] ownerBaseline(ArrivalPlanSheetCacheStore sheetCache,
                                       String archiveId, String viewer, byte[] master) {
        String key = ArrivalPlanArchiveFilter.plainName(viewer);
        byte[] cached = sheetCache.getOwnerView(archiveId, key);
        return cached != null ? cached : master;
    }
}