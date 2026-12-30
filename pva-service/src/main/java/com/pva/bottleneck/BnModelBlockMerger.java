package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;

/** 机种 Sheet 料号块列合并（采购/公用专用/库存/版本描述供应商等）。 */
final class BnModelBlockMerger {

    private static final DataFormatter FMT = new DataFormatter();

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
        // 风险/订单风险跟料号一样整组合并；块内其余行仍留同值，筛选才能整组留下
        mergeCol(sheet, r1, r2, BnOutLayout.COL_ORD_RISK - 1);
        mergeCol(sheet, r1, r2, BnOutLayout.COL_PROD_RISK - 1);
        mergeCol(sheet, r1, r2, BnOutLayout.COL_SHARED - 1);
        mergeCol(sheet, r1, r2, BnOutLayout.COL_CATEGORY - 1);
        // 采购跟料号一样：一个料号时合并；大替代竖排且采购员不一致时不合并
        if (!altGroupSiblings || sameBuyOnPnRows(sheet, r1, r2)) {
            mergeCol(sheet, r1, r2, BnOutLayout.COL_BUY - 1);
        }
        mergeCol(sheet, r1, r2, BnOutLayout.COL_VER - 1);
        mergeCol(sheet, r1, r2, BnOutLayout.COL_DESC - 1);
        // 供应商跟原来料号一样：只有一个料号时合并，多个料号分开写
        if (!altGroupSiblings) {
            mergeCol(sheet, r1, r2, BnOutLayout.COL_SUPP - 1);
        }
        if (mergeLt) {
            mergeCol(sheet, r1, r2, BnOutLayout.COL_LT - 1);
        }
        mergeCol(sheet, r1, r2, BnOutLayout.COL_OVER_ISSUE - 1);
        // RD/MFG 库存与 OPO/未清参与 gap 块内 SUM，不合并
        if (!altGroupSiblings) {
            mergeCol(sheet, r1, r2, BnOutLayout.COL_PN - 1);
        }
        for (int c = tailStart; c <= tailStart + 8; c++) {
            mergeCol(sheet, r1, r2, c - 1);
        }
    }

    private static boolean sameBuyOnPnRows(Sheet sheet, int r1, int r2) {
        int pnCol = BnOutLayout.COL_PN - 1;
        int buyCol = BnOutLayout.COL_BUY - 1;
        String first = null;
        boolean any = false;
        for (int r = r1; r <= r2; r++) {
            Row row = sheet.getRow(r);
            Cell pnCell = row == null ? null : row.getCell(pnCol);
            String pn = pnCell == null ? "" : FMT.formatCellValue(pnCell).trim();
            if (pn.isEmpty()) {
                continue;
            }
            any = true;
            Cell buyCell = row.getCell(buyCol);
            String buy = buyCell == null ? "" : FMT.formatCellValue(buyCell).trim();
            if (first == null) {
                first = buy;
            } else if (!first.equals(buy)) {
                return false;
            }
        }
        return any;
    }

    private static void mergeCol(Sheet sheet, int r1, int r2, int col0) {
        if (r2 <= r1) {
            return;
        }
        sheet.addMergedRegion(new CellRangeAddress(r1, r2, col0, col0));
    }
}
