package com.pva.bottleneck;

import java.lang.reflect.Field;

/** 单测前清掉 {@link BnImportBatch} 静态缓存，避免 mock Jdbc 误判批次开关。 */
final class BnTestImportBatchReset {

    private BnTestImportBatchReset() {
    }

    static void clearCachedEnabledFlag() {
        try {
            Field f = BnImportBatch.class.getDeclaredField("enabled");
            f.setAccessible(true);
            f.set(null, null);
        } catch (ReflectiveOperationException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
