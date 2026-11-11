package com.poi.bottleneck;

/**
 * 与 modBottleneckIntegrate.bas 对齐的常量（集成数据·公式版）。
 */
public final class BottleneckConstants {

    private BottleneckConstants() {
    }

    public static final int ROW_HDR = 2;
    public static final int ROW_PLAN_SUM = 3;
    /** 输出表：周列→投产源列号（每列只写一次，块内公式 INDEX(d,,$S$3) 引用） */
    public static final int ROW_WEEK_META_PLAN = 3;
    /** 输出表：周列→到料源列号 */
    public static final int ROW_WEEK_META_ARRIVE = 4;
    /** 输出表：周列→RD 源列号 */
    public static final int ROW_WEEK_META_RD = 5;
    public static final int ROW_PCBA = 4;
    public static final int ROW_DATA_START = 5;
    /** 输出表数据区起点（对齐 VBA {@code OUT_ROW_DATA_START=3}，不再预留 3~5 行隐藏区） */
    public static final int OUT_ROW_DATA_START = 3;
    public static final int OUT_ROW_HDR_LAST = 2;
    public static final int BLOCK_SIZE = 5;
    public static final int GROUP_HDR_ROWS = 1;

    public static final int PLAN_COL_MODEL = 2;
    public static final int PLAN_COL_PROC = 3;
    public static final int PLAN_COL_WEEK_START = 4;

    public static final int BOM_COL_PROJECT = 3;
    public static final int BOM_COL_MODEL = 4;
    public static final int BOM_COL_PROC = 6;
    public static final int BOM_COL_PARENT = 9;
    public static final int BOM_COL_PN = 10;
    public static final int BOM_COL_DESC = 14;
    public static final int BOM_COL_QTY = 15;
    public static final int BOM_COL_SCRAP = 16;
    public static final int BOM_COL_SUPP = 17;

    public static final int MAT_COL_PN = 3;
    public static final int MAT_COL_VER = 4;
    public static final int MAT_COL_DESC = 5;
    public static final int MAT_COL_BUY = 6;
    public static final int MAT_COL_MOQ = 10;
    public static final int MAT_COL_CATEGORY = 17;
    public static final int MAT_COL_LT = 24;

    public static final int COL_PROD_RISK = 1;
    public static final int COL_ORD_RISK = 2;
    /** @deprecated 使用 {@link #COL_PROD_RISK} */
    public static final int COL_RISK = COL_PROD_RISK;
    public static final int COL_REMARK = 3;
    public static final int COL_SHARED = 4;
    public static final int COL_CATEGORY = 5;
    public static final int COL_RD_STK_M5000 = 6;
    public static final int COL_RD_STK_M2000 = 7;
    public static final int COL_MFG_STK_M5000 = 8;
    public static final int COL_MFG_STK_M2000 = 9;
    public static final int COL_MFG_STK_M1000 = 10;
    public static final int COL_BUY = 11;
    public static final int COL_PN = 12;
    public static final int COL_VER = 13;
    public static final int COL_DESC = 14;
    public static final int COL_SUPP = 15;
    public static final int COL_LT = 16;
    public static final int COL_OVER_ISSUE = 17;
    public static final int COL_RD_STK = 18;
    public static final int COL_RD_OPEN = 19;
    public static final int COL_RD_OPR = 20;
    public static final int COL_ITEM = 21;
    public static final int COL_QTY = 22;
    public static final int COL_WEEK_START = 23;
    public static final int ROW_LT_DAYS = 1;
    public static final int COL_TAIL_START = 52;
    public static final int COL_TAIL_AX = 56;
    public static final int COL_TAIL_AY = 57;
    public static final int COL_TAIL_END = 61;
    /** 负数红字条件格式末列 BF（含 AV~BF 尾部指标，宽于周列 AU） */
    public static final int COL_NEGATIVE_RED_FONT_END = 59;
    public static final int COL_OUTPUT_MAX = 131;
    public static final int OUTPUT_TRAILING_BLANK_COLS = 10;
    public static final int OUTPUT_SHEET_MODEL_TAIL_LEN = 25;

    public static final String PCBA_PREFIX = "504-";
    public static final String ITEM_PCBA = "PCBA";
    public static final String MAT_KEY_SEP = "|#|";

    public static final String STK_FAC_1000 = "1000";
    public static final String STK_FAC_2000 = "2000";
    public static final String STK_FAC_2001 = "2001";
    public static final String STK_FAC_2002 = "2002";
    public static final String STK_FAC_3000 = "3000";
    public static final String STK_FAC_5000 = "5000";
    public static final String STK_FAC_5001 = "5001";
    public static final String STK_FAC_6000 = "6000";
    public static final String STK_FAC_7000 = "7000";

    public static final int LAYOUT_EMBED_ROW = 130;
    public static final int LAYOUT_EMBED_COL = 53;
    public static final int LAYOUT_EMBED_ROWS = 9;
    public static final String MARKER_LAYOUT_EMBED = "LAYOUT_EMBED_V1";
    public static final String USER_CLIENT_MARKER = "USER_CLIENT_TEMPLATE_V2";
    public static final String USER_SHEET_NAME = "用户端模板";
    public static final String USER_CACHE_MARKER = "BOTTLENECK_USER_CACHE_V1";
    public static final String OUTPUT_SHEET_MARKER = "BOTTLENECK_OUT_V1";
    public static final String OUTPUT_SHEET_MARKER_ADDR = "DZ1";
    /**
     * 输出表完整机种名落点（1-based，紧挨标记列左侧 DY1）。
     * Sheet 名仅保留机种末尾 {@link #OUTPUT_SHEET_MODEL_TAIL_LEN} 字，机种对比必须以本格为准。
     */
    public static final int OUTPUT_SHEET_MODEL_KEY_COL = COL_OUTPUT_MAX - 1;

    /** 对齐 modOperationLog.bas */
    public static final String OP_LOG_SHEET_MARKER = "OP_LOG_SHEET_V1";
    public static final String OP_LOG_SHEET_NAME = "操作日志";
    public static final int OP_LOG_HDR_ROW = 1;
    public static final int OP_LOG_DATA_START = 2;
    public static final int OP_LOG_MAX_ROWS = 5000;
    public static final int OP_LOG_COL_SEQ = 1;
    public static final int OP_LOG_COL_TIME = 2;
    public static final int OP_LOG_COL_OP = 3;
    public static final int OP_LOG_COL_STEP = 4;
    public static final int OP_LOG_COL_DETAIL = 5;
    public static final int OP_LOG_COL_ELAPSED = 6;
    public static final int OP_LOG_COL_STATUS = 7;
    public static final int OP_LOG_MARKER_COL = 26;

    public static final int UI_LIST_START_ROW = 12;
    public static final int UI_LIST_MAX_ROW = 120;
    public static final int UI_COL_NAME = 4;
    public static final int UI_COL_HDR_ROW = 7;
    public static final int DEFAULT_SHEET_HDR_ROW = 1;

    public static final String SHEET_PLAN = "投产计划";
    public static final String SHEET_MAT = "物料主数据";
    public static final String SHEET_STOCK = "库存数据";
    public static final String SHEET_RD = "RD总需求";
    public static final String SHEET_ARRIVE = "到料计划";
    public static final String SHEET_ALT_GROUP = "替代组";
    public static final String OUT_PREFIX = "瓶颈汇总明细";

    /** 库存/周列数值：千分位，0 显示「-」（对齐用户端 BA 内嵌料号主行版式） */
    public static final String NUM_FMT_STOCK_THOUSAND = "#,##0_);(#,##0;\"-\"";

    public static final String[] REQUIRED_DOWNLOAD_SHEETS = {SHEET_MAT, SHEET_RD, SHEET_STOCK};
}
