package com.pva.bottleneck;

/**
 * 瓶颈汇总/机种输出表版式（对齐 poi {@link com.poi.bottleneck.BottleneckConstants}）。
 */
public final class BnOutLayout {

    /** 按料号块展开的分配前/后明细（原「瓶颈汇总」全量表）。 */
    /** 瓶颈全量导出内 Sheet 名（与历史模板一致，勿与上传页「RD需求汇总」混淆）。 */
    public static final String DEMAND_DETAIL_SHEET = "需求汇总";
    /** 仅含紧急停线 / 高风险 / 潜在风险料号的汇总表。 */
    public static final String SUMMARY_SHEET = "瓶颈汇总";

    public static final int ROW_LT_DAYS = 1;
    public static final int ROW_HDR = 2;
    public static final int ROW_WEEK_META_PLAN = 3;
    public static final int ROW_WEEK_META_ARRIVE = 4;
    public static final int ROW_WEEK_META_RD = 5;
    /** 机种 Sheet 风险判定辅助行（周/月列类型标记，隐藏）。 */
    public static final int ROW_RISK_KIND = ROW_WEEK_META_RD;
    public static final int ROW_DATA_START = 3;
    /** 单机种料号块：机型 + 其他机种 + 到料 + 投产缺口 + 订单缺口。 */
    public static final int BLOCK_SIZE = 5;
    /** 料号块尾部固定行数（其他机种 / 到料 / 投产缺口 / 订单缺口）。 */
    public static final int BLOCK_TAIL_ROWS = 4;
    public static final int GROUP_HDR_ROWS = 1;

    /** 分机种料号块行数：机种行数 + {@link #BLOCK_TAIL_ROWS}。 */
    public static int modelBlockSize(int modelCount) {
        return Math.max(1, modelCount) + BLOCK_TAIL_ROWS;
    }

    public static final int COL_RISK = 1;
    public static final int COL_REMARK = 2;
    public static final int COL_SHARED = 3;
    public static final int COL_CATEGORY = 4;
    public static final int COL_RD_STK_M5000 = 5;
    public static final int COL_RD_STK_M2000 = 6;
    public static final int COL_RD_OPR = 7;
    public static final int COL_BUY = 8;
    public static final int COL_PN = 9;
    public static final int COL_VER = 10;
    public static final int COL_DESC = 11;
    public static final int COL_SUPP = 12;
    public static final int COL_LT = 13;
    public static final int COL_OVER_ISSUE = 14;
    public static final int COL_RD_STK = 15;
    public static final int COL_RD_OPEN = 16;
    public static final int COL_ITEM = 17;
    public static final int COL_QTY = 18;
    public static final int COL_WEEK_START = 19;
    /** 最大周列数（S~AU）；超出时尾部列仍从 {@link #tailStartCol(int)} 起算。 */
    public static final int COL_TAIL_START = 48;
    public static final int COL_TAIL_END = 57;
    public static final int TAIL_COLUMN_COUNT = 10;
    public static final int COL_OUTPUT_MAX = 130;
    public static final int COL_MODEL_KEY = 129;
    public static final int COL_MARKER = 130;
    public static final int OUTPUT_SHEET_MODEL_TAIL_LEN = 25;
    public static final String OUTPUT_MARKER = "BOTTLENECK_OUT_V1";

    public static final String PCBA_PREFIX = "504-";
    public static final String ITEM_PCBA = "PCBA";
    public static final String ITEM_COC = "COC";
    public static final String ITEM_CB = "CB";

    private static final String[] CANON_PLAN_PROCS = {
            ITEM_PCBA, ITEM_COC, ITEM_CB, "BOSA", "MODULE"
    };

    public static final String STK_FAC_1000 = "1000";
    public static final String STK_FAC_2000 = "2000";
    public static final String STK_FAC_5000 = "5000";

    private BnOutLayout() {
    }

    public static boolean isPcbaProcess(String process) {
        if (process == null) {
            return false;
        }
        String p = process.trim();
        return ITEM_PCBA.equalsIgnoreCase(p) || p.startsWith(PCBA_PREFIX);
    }

    public static String processDisplay(String processOrPcba) {
        return resolvePlanProc(processOrPcba);
    }

    /** BOM/计划制程端 → 机种表组头（PCBA / COC / CB …）。 */
    public static String resolvePlanProc(String processOrPcba) {
        if (processOrPcba == null || processOrPcba.isEmpty()) {
            return ITEM_PCBA;
        }
        String p = processOrPcba.trim();
        if (ITEM_PCBA.equalsIgnoreCase(p) || p.startsWith(PCBA_PREFIX)) {
            return ITEM_PCBA;
        }
        if (ITEM_COC.equalsIgnoreCase(p)) {
            return ITEM_COC;
        }
        if (ITEM_CB.equalsIgnoreCase(p) || p.toUpperCase().startsWith("CB")) {
            return ITEM_CB;
        }
        if ("Module".equalsIgnoreCase(p) || "MODULE".equalsIgnoreCase(p)) {
            return "MODULE";
        }
        for (String canon : CANON_PLAN_PROCS) {
            if (canon.equalsIgnoreCase(p)) {
                return canon;
            }
        }
        return p;
    }

    public static String[] canonPlanProcs() {
        return CANON_PLAN_PROCS;
    }

    /** 投产/分 Sheet 制程组头排序：PCBA → COC → CB → BOSA → MODULE。 */
    public static int planProcOrderIndex(String planProc) {
        String canon = resolvePlanProc(planProc);
        for (int i = 0; i < CANON_PLAN_PROCS.length; i++) {
            if (CANON_PLAN_PROCS[i].equalsIgnoreCase(canon)) {
                return i;
            }
        }
        return CANON_PLAN_PROCS.length + 1;
    }

    /** 机种 Sheet 制程组头行（PCBA / COC / CB / BOSA / Module …）统一黄底。 */
    public static boolean isProcGroupHeader(String planProc) {
        String p = resolvePlanProc(planProc);
        for (String canon : CANON_PLAN_PROCS) {
            if (canon.equalsIgnoreCase(p)) {
                return true;
            }
        }
        return false;
    }

    /** 周列与尾部指标列之间的空列（对齐模板：缺料天数不与最后一周月列贴在一起）。 */
    public static final int TAIL_GAP_COLUMNS = 1;

    /** 最后一周列之后、尾部指标之前的空列。 */
    public static int tailGapCol(int weekCount) {
        return COL_WEEK_START + Math.max(weekCount, 0);
    }

    /** 尾部指标列起点 = 空列之后（对齐模板 AS/AV 随周数右移）。 */
    public static int tailStartCol(int weekCount) {
        return tailGapCol(weekCount) + TAIL_GAP_COLUMNS;
    }

    public static int periodEndCol(int weekCount) {
        int weeks = Math.max(weekCount, 0);
        if (weeks <= 0) {
            return COL_WEEK_START;
        }
        return tailGapCol(weekCount) - 1;
    }

    public static int tailEndCol(int weekCount) {
        return tailStartCol(weekCount) + TAIL_COLUMN_COUNT - 1;
    }

    public static boolean canonProcMatches(String canon, String procKey) {
        if (canon == null || procKey == null) {
            return false;
        }
        if (canon.equalsIgnoreCase(procKey)) {
            return true;
        }
        if (ITEM_PCBA.equals(canon)) {
            return isPcbaProcess(procKey);
        }
        if (ITEM_CB.equals(canon)) {
            return ITEM_CB.equalsIgnoreCase(procKey) || procKey.toUpperCase().startsWith("CB");
        }
        return false;
    }
}
