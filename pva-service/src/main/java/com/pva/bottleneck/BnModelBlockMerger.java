package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;

/** 机种 Sheet 料号块列合并（采购/公用专用/库存/版本描述供应商等）。 */
final class BnModelBlockMerger {

    private BnModelBlockMerger() {
    }

    static void apply(Sheet sheet, int baseRow, boolean altGroupSiblings, int weekCount) {
        apply(sheet, baseRow, altGroupSiblings, weekCount, BnOutLayout.BLOCK_SIZE, true);
    }

    static void apply(Sheet sheet, int baseRow, boolean altGroupSiblings, int weekCount, int blockSize) {
        apply(sheet, baseRow, altGroupSiblings, weekCount, blockSize, true);
    }

    /**
     * @param mergeLt 主/替代 L/T 相同时合并；不同则各料号行各自展示，不合并
     */
    static void apply(Sheet sheet, int baseRow, boolean altGroupSiblings, int weekCount, int blockSize,
                      boolean mergeLt) {
        int r1 = baseRow - 1;
        int r2 = baseRow + Math.max(1, blockSize) - 2;
        int tailStart = BnOutLayout.tailStartCol(weekCount);
        mergeCol(sheet, r1, r2, BnOutLayout.COL_RISK - 1);
        mergeCol(sheet, r1, r2, BnOutLayout.COL_SHARED - 1);
        mergeCol(sheet, r1, r2, BnOutLayout.COL_CATEGORY - 1);
        mergeCol(sheet, r1, r2, BnOutLayout.COL_BUY - 1);
        mergeCol(sheet, r1, r2, BnOutLayout.COL_VER - 1);
        mergeCol(sheet, r1, r2, BnOutLayout.COL_DESC - 1);
        mergeCol(sheet, r1, r2, BnOutLayout.COL_SUPP - 1);
        if (mergeLt) {
            mergeCol(sheet, r1, r2, BnOutLayout.COL_LT - 1);
        }
        mergeCol(sheet, r1, r2, BnOutLayout.COL_OVER_ISSUE - 1);
        // E/F/G/O/P 参与 gapOrd/gapProd 块内 SUM，不合并；大替代各料号行自填库存/OPR
        if (!altGroupSiblings) {
            mergeCol(sheet, r1, r2, BnOutLayout.COL_PN - 1);
        }
        for (int c = tailStart; c <= tailStart + 8; c++) {
            mergeCol(sheet, r1, r2, c - 1);
        }
    }

    private static void mergeCol(Sheet sheet, int r1, int r2, int col0) {
        if (r2 <= r1) {
            return;
        }
        sheet.addMergedRegion(new CellRangeAddress(r1, r2, col0, col0));
    }
}
