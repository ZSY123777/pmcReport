package com.pva.bottleneck;

import org.apache.poi.xssf.usermodel.XSSFSheet;

/** 机种 Sheet 投产/订单缺口周列：结果为负时字体红色（L/T 绿/灰底见 {@link BnOrdGapWeekStyle}，刷在订单缺口行）。 */
final class BnModelGapFormatter {

    private static final String PROD_GAP = "投产缺口";
    private static final String ORD_GAP = "订单缺口";

    private BnModelGapFormatter() {
    }

    static void applySheet(XSSFSheet sheet, int firstDataRow, int lastDataRow, int lastWeekCol) {
        BnNegativeGapFormatting.applyLabelRows(sheet, firstDataRow, lastDataRow, BnOutLayout.COL_ITEM,
                BnOutLayout.COL_WEEK_START, lastWeekCol, PROD_GAP, ORD_GAP);
    }
}
