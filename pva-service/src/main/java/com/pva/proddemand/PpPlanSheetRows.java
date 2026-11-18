package com.pva.proddemand;

/**
 * 投产明细 / 良率表布局：第 1 行表头，第 2 行起数据（已去掉原模版前两行说明/月份带）。
 */
public final class PpPlanSheetRows {

    /** Excel 1-based 表头行 */
    public static final int HEADER_ROW_1 = 1;
    /** Excel 1-based 首行数据 */
    public static final int DATA_START_ROW_1 = 2;
    /** POI 0-based 表头行 */
    public static final int HEADER_ROW_0 = HEADER_ROW_1 - 1;
    /** POI 0-based 首行数据 */
    public static final int DATA_START_ROW_0 = DATA_START_ROW_1 - 1;
    /** 导出裁剪时保留的表头行数 */
    public static final int DETAIL_YIELD_HEADER_ROWS = 1;

    private PpPlanSheetRows() {
    }

    /** 旧模版在表头之上另有月份带行 */
    public static boolean hasLegacyMonthBandRow(int headerRow1) {
        return headerRow1 > 2;
    }
}