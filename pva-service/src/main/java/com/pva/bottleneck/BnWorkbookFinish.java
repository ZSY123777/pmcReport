package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 导出落盘：POI 写值/样式 → zip 内直写公式（不经 POI 公式引擎）。
 */
final class BnWorkbookFinish {

    private BnWorkbookFinish() {
    }

    static byte[] finishExport(SXSSFWorkbook wb, int weekCount, BnFormulaRegistry registry) throws IOException {
        flushAll(wb);
        Path tmp = Files.createTempFile("bn-wb-", ".xlsx");
        try {
            try (OutputStream out = Files.newOutputStream(tmp)) {
                wb.write(out);
            }
            return BnZipXlsxFinisher.finish(tmp, registry);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /** @deprecated tests only */
    @Deprecated
    static byte[] finishExport(SXSSFWorkbook wb, int weekCount) throws IOException {
        return finishExport(wb, weekCount, BnExportSession.registry());
    }

    /** @deprecated tests only */
    @Deprecated
    static void beforeWrite(SXSSFWorkbook wb, int weekCount) throws IOException {
        flushAll(wb);
    }

    private static void flushAll(SXSSFWorkbook wb) throws IOException {
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet sheet = wb.getSheetAt(i);
            if (sheet instanceof SXSSFSheet) {
                ((SXSSFSheet) sheet).flushRows();
            }
        }
    }

}
