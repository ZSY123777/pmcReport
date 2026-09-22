package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Sheet;

/**
 * 分机种 Sheet 横向列折叠：仅左侧属性列组（品类/版本/库存等）与尾部指标列默认收起；
 * S 列起的周/月日期列不做分组，避免出现折叠符号。
 */
final class BnModelColumnOutline {

    private BnModelColumnOutline() {
    }

    static void apply(Sheet sheet, BnExportContext ctx) {
        if (sheet == null || ctx == null) {
            return;
        }
        groupAndCollapse(sheet, BnOutLayout.COL_CATEGORY, BnOutLayout.COL_BUY);
        groupAndCollapse(sheet, BnOutLayout.COL_VER, BnOutLayout.COL_SUPP);
        groupAndCollapse(sheet, BnOutLayout.COL_OVER_ISSUE, BnOutLayout.COL_RD_OPEN);
        int tailStart = BnOutLayout.tailStartCol(ctx.weekCount());
        int tailEnd = BnOutLayout.tailEndCol(ctx.weekCount());
        groupAndCollapse(sheet, tailStart, tailEnd);
    }

    private static void groupAndCollapse(Sheet sheet, int colStart1, int colEnd1) {
        groupColumns(sheet, colStart1, colEnd1);
        collapseColumn(sheet, colStart1);
    }

    private static void groupColumns(Sheet sheet, int colStart1, int colEnd1) {
        if (colEnd1 <= colStart1) {
            return;
        }
        sheet.groupColumn(colStart1 - 1, colEnd1 - 1);
    }

    private static void collapseColumn(Sheet sheet, int colStart1) {
        sheet.setColumnGroupCollapsed(colStart1 - 1, true);
    }
}
