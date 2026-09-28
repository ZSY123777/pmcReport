package com.pva.bottleneck;

/** RD需求汇总 Sheet 版式（上传页签「RD需求汇总」，兼容旧名「需求汇总」）。 */
public final class DemandSummaryLayout {

    public static final String SHEET_NAME = "RD需求汇总";
    public static final String LEGACY_SHEET_NAME = "需求汇总";
    /** 瓶颈全量导出内嵌：与上传文件同版式的需求汇总（分配明细另 Sheet「需求汇总」会冲突，用此名）。 */
    public static final String UPLOAD_INTEGRATED_SHEET = "需求汇总-上传";
    /** 表头行高（磅）；按表头文字行数微调，勿用过大固定值。 */
    public static final float HEADER_ROW_HEIGHT_PT = BnSheetTheme.RdDemand.HEADER_HEIGHT;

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
