package com.pva.bottleneck;

/** 需求汇总 Sheet 版式（RD SMT 总需求模版 · 需求汇总）。 */
public final class DemandSummaryLayout {

    public static final String SHEET_NAME = "需求汇总";

    public static final int GROUP_ROW = 1;
    public static final int HEADER_ROW = 2;
    public static final int DATA_START_ROW = 3;

    public static final int COL_BOM_MATERIAL = 12;
    public static final int FIRST_FIXED_COL = 2;
    /** 导出默认末列：含「大替代组优先级」后的「需求用量」列。 */
    public static final int LAST_FIXED_COL = 26;
    public static final int FIRST_PERIOD_COL = 27;
    public static final int MAX_PERIOD_COL = 200;

    private DemandSummaryLayout() {
    }
}
