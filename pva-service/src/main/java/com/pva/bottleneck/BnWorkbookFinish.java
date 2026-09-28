package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFSheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 导出落盘两阶段（与「整本 POI 写 xlsx」的关系见 {@link BnZipXlsxFinisher}）：
 * <ol>
 *   <li>POI {@code wb.write}：把单元格值/样式/合并等写成标准 xlsx（zip），公式格在 POI 里多为空壳</li>
 *   <li>{@link BnZipXlsxFinisher}：只 patch 登记簿里的 worksheet.xml，写入 {@code <f>}，不经 POI 公式引擎</li>
 * </ol>
 */
final class BnWorkbookFinish {

    private BnWorkbookFinish() {
    }

    static byte[] finishExport(SXSSFWorkbook wb, int weekCount, BnFormulaRegistry registry) throws IOException {
        int summarySlot = BnSheetNames.rawSheets().size();
        boolean fullBottleneckWorkbook = wb.getSheetIndex(BnSheetNames.ALT_GROUP) >= 0
                && wb.getNumberOfSheets() > summarySlot;
        if (fullBottleneckWorkbook && wb.getSheetIndex(BnSummaryLayout.SHEET) >= 0) {
            wb.setSheetOrder(BnSummaryLayout.SHEET, summarySlot);
            summarySlot++;
        }
        if (fullBottleneckWorkbook && wb.getSheetIndex(BnSummaryLayout.SHEET_RISK) >= 0) {
            wb.setSheetOrder(BnSummaryLayout.SHEET_RISK, summarySlot);
        }
        if (registry != null) {
            registry.alignToWorkbook(wb);
        }
        flushAll(wb);
        BnModelColumnOutline.applyAllModelSheets(wb, weekCount);
        Path tmp = Files.createTempFile("bn-wb-", ".xlsx");
        try {
            long tWrite = System.currentTimeMillis();
            try (OutputStream out = Files.newOutputStream(tmp)) {
                wb.write(out);
            }
            BnExportSession.finishPoiWriteMs(System.currentTimeMillis() - tWrite);
            long tZip = System.currentTimeMillis();
            byte[] out = BnZipXlsxFinisher.finish(tmp, registry);
            BnExportSession.finishZipInjectMs(System.currentTimeMillis() - tZip);
            return out;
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
