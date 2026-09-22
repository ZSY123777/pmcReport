package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Sheet;

/** 导出表冻结表头行（及机种/汇总表左侧固定列）。 */
final class BnExportFreeze {

    private BnExportFreeze() {
    }

    /** 冻结表头行（含该行）：rowSplit 为 Excel 1-based 表头行号。 */
    static void belowHeaderRow(Sheet sheet, int headerRow1) {
        if (sheet == null || headerRow1 < 1) {
            return;
        }
        sheet.createFreezePane(0, headerRow1);
    }

    static void modelOutput(Sheet sheet) {
        if (sheet == null) {
            return;
        }
        sheet.createFreezePane(BnOutLayout.COL_WEEK_START - 1, BnOutLayout.ROW_HDR);
    }

    /** 仅冻结表头行，横向滚动不锁列。 */
    static void summary(Sheet sheet) {
        if (sheet == null) {
            return;
        }
        sheet.createFreezePane(0, BnSummaryLayout.ROW_HDR);
    }
}
