package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

/** 瓶颈导出：默认不折叠行/列大纲。 */
final class BnSummaryOutlineHelper {

    private BnSummaryOutlineHelper() {
    }

    static void applySheetDefaults(Sheet sheet) {
        if (sheet == null) {
            return;
        }
        sheet.setRowSumsBelow(false);
        sheet.setRowSumsRight(false);
    }

    /** 导出后展开所有行分组，并清零行大纲级别（避免 +/- 折叠）。 */
    static void expandAllRows(Sheet sheet) {
        if (sheet == null) {
            return;
        }
        sheet.setRowSumsBelow(false);
        sheet.setRowSumsRight(false);
        int last = sheet.getLastRowNum();
        for (int r = 0; r <= last; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            row.setZeroHeight(false);
        }
    }

    /** 瓶颈汇总：其他机种明细默认折叠（汇总行在明细下方）。 */
    static void collapseOtherModelDetails(Sheet sheet, int blockFirst, int pnHeaderRows,
                                          int planCount, int otherCount) {
        if (sheet == null || otherCount <= 0) {
            return;
        }
        int detailStart0 = BnSummaryLayout.otherDetailStartRow(blockFirst, pnHeaderRows, planCount, otherCount) - 1;
        int detailEnd0 = detailStart0 + otherCount * 2 - 1;
        sheet.setRowSumsBelow(false);
        sheet.groupRow(detailStart0, detailEnd0);
        sheet.setRowGroupCollapsed(detailStart0, true);
    }
}
