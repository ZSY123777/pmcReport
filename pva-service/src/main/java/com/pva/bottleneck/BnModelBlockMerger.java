package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;

/** 机种 Sheet 料号块列合并（采购/公用专用/库存/版本描述供应商等）。 */
final class BnModelBlockMerger {

    private BnModelBlockMerger() {
    }

    static void apply(Sheet sheet, int baseRow, boolean altGroupSiblings, int weekCount) {
        int r1 = baseRow - 1;
        int r2 = baseRow + BnOutLayout.BLOCK_SIZE - 2;
        int tailStart = BnOutLayout.tailStartCol(weekCount);
        mergeCol(sheet, r1, r2, BnOutLayout.COL_RISK - 1);
        mergeCol(sheet, r1, r2, BnOutLayout.COL_SHARED - 1);
        mergeCol(sheet, r1, r2, BnOutLayout.COL_CATEGORY - 1);
        mergeCol(sheet, r1, r2, BnOutLayout.COL_RD_STK_M5000 - 1);
        mergeCol(sheet, r1, r2, BnOutLayout.COL_RD_STK_M2000 - 1);
        mergeCol(sheet, r1, r2, BnOutLayout.COL_RD_OPR - 1);
        mergeCol(sheet, r1, r2, BnOutLayout.COL_BUY - 1);
        mergeCol(sheet, r1, r2, BnOutLayout.COL_VER - 1);
        mergeCol(sheet, r1, r2, BnOutLayout.COL_DESC - 1);
        mergeCol(sheet, r1, r2, BnOutLayout.COL_SUPP - 1);
        mergeCol(sheet, r1, r2, BnOutLayout.COL_LT - 1);
        mergeCol(sheet, r1, r2, BnOutLayout.COL_OVER_ISSUE - 1);
        mergeCol(sheet, r1, r2, BnOutLayout.COL_RD_STK - 1);
        mergeCol(sheet, r1, r2, BnOutLayout.COL_RD_OPEN - 1);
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
