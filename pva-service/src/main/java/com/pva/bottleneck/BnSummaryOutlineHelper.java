package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Sheet;

/** 瓶颈汇总：其他机种明细行默认向上折叠（汇总行在明细下方、总需求之上）。 */
final class BnSummaryOutlineHelper {

    private BnSummaryOutlineHelper() {
    }

    static void applySheetDefaults(Sheet sheet) {
        if (sheet == null) {
            return;
        }
        sheet.setRowSumsBelow(false);
    }

    static void collapseOtherModelDetails(Sheet sheet, int blockFirst, int pnHeaderRows,
                                          int planCount, int otherCount) {
        if (sheet == null || otherCount <= 0) {
            return;
        }
        int detailStart0 = BnSummaryLayout.otherDetailStartRow(blockFirst, pnHeaderRows, planCount, otherCount) - 1;
        int detailEnd0 = detailStart0 + otherCount * 2 - 1;
        sheet.groupRow(detailStart0, detailEnd0);
        sheet.setRowGroupCollapsed(detailStart0, true);
    }
}
