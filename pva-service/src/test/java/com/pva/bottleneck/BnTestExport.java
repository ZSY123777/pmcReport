package com.pva.bottleneck;

import org.apache.poi.xssf.streaming.SXSSFWorkbook;

import java.io.IOException;

/** 测试导出：统一打开公式登记会话。 */
final class BnTestExport {

    private BnTestExport() {
    }

    static byte[] finish(SXSSFWorkbook wb, int weekCount) throws IOException {
        BnFormulaRegistry registry = BnExportSession.registry();
        return BnWorkbookFinish.finishExport(wb, weekCount, registry);
    }

    static void open() {
        BnTestImportBatchReset.clearCachedEnabledFlag();
        BnExportPrefetch.setSyncPrefetch(true);
        BnExportSession.open();
    }

    static void close() {
        BnExportSession.close();
        BnExportPrefetch.setSyncPrefetch(false);
    }
}
