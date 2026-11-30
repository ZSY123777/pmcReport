package com.pva.bottleneck;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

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
    /** 单机种料号块默认参考行数（多机种块见 {@link #modelBlockSize(int)}）。 */
    public static final int BLOCK_SIZE = 5;
    /** 料号块尾部固定行数（其他机种 / 到料 / 投产缺口 / 订单缺口）。 */
    public static final int BLOCK_TAIL_ROWS = 4;
    public static final int GROUP_HDR_ROWS = 1;

    /** 分机种料号块行数：机种行数 + {@link #BLOCK_TAIL_ROWS}。 */
    public static int modelBlockSize(int modelCount) {
        return Math.max(1, modelCount) + BLOCK_TAIL_ROWS;
    }

    // ── 分机种 Sheet 列顺序（按用户图，不折叠）──
    // A~G ：图上未提到的列（订单风险 / 品类 / RD库存×2 / MFG库存×3）
    // H~V ：图上的 15 列，顺序固定，紧贴 W 列日期
    public static final int COL_ORD_RISK = 1;
    public static final int COL_CATEGORY = 2;
    public static final int COL_RD_STK_M5000 = 3;
    public static final int COL_RD_STK_M2000 = 4;
    public static final int COL_MFG_STK_M5000 = 5;
    public static final int COL_MFG_STK_M2000 = 6;
    public static final int COL_MFG_STK_M1000 = 7;

    public static final int COL_PROD_RISK = 8;
    /** @deprecated 使用 {@link #COL_PROD_RISK} */
    public static final int COL_RISK = COL_PROD_RISK;
    public static final int COL_REMARK = 9;
    public static final int COL_SHARED = 10;
    public static final int COL_OVER_ISSUE = 11;
    /** ICORD-审核中PR（原「RD OPR-总」）。 */
    public static final int COL_RD_OPR = 12;
    public static final int COL_BUY = 13;
    /** BOM料号（表头「物料号」）。 */
    public static final int COL_PN = 14;
    public static final int COL_VER = 15;
    public static final int COL_DESC = 16;
    public static final int COL_SUPP = 17;
    public static final int COL_LT = 18;
    /** 库存-SZ（RD 1000 厂库存）。 */
    public static final int COL_RD_STK = 19;
    /** 未清（RD未清-总）。 */
    public static final int COL_RD_OPEN = 20;
    public static final int COL_ITEM = 21;
    public static final int COL_QTY = 22;

    public static final int COL_WEEK_START = 23;
    /** 最大周列数；超出时尾部列仍从 {@link #tailStartCol(int)} 起算。 */
    public static final int COL_TAIL_START = 52;
    public static final int COL_TAIL_END = 61;
    public static final int TAIL_COLUMN_COUNT = 10;
    public static final int COL_OUTPUT_MAX = 131;
    public static final int COL_MODEL_KEY = 130;
    public static final int COL_MARKER = 131;
    /**
     * @deprecated 旧逻辑按「保留末尾 N 字」截 sheet 名，会把机种前缀切掉。
     * 现由 {@link BnExcelRef#sheetNameForModel(String)} 保留完整名（≤31）。
     */
    @Deprecated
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
    public static final String STK_FAC_2001 = "2001";
    public static final String STK_FAC_2002 = "2002";
    public static final String STK_FAC_3000 = "3000";
    public static final String STK_FAC_5000 = "5000";
    public static final String STK_FAC_5001 = "5001";
    public static final String STK_FAC_6000 = "6000";
    public static final String STK_FAC_7000 = "7000";

    /** RD库存-5000/5001 取值厂。 */
    public static final List<String> RD_STK_PLANTS_5000 = List.of(STK_FAC_5000, STK_FAC_5001);
    /** RD库存-2000/2002 取值厂（与导出表头一致）。 */
    public static final List<String> RD_STK_PLANTS_2000 = List.of(STK_FAC_2000, STK_FAC_2002);
    /** RD库存-1000 取值厂。 */
    public static final List<String> RD_STK_PLANTS_1000 = List.of(STK_FAC_1000);
    /** MFG库存-5000/5001。 */
    public static final List<String> MFG_STK_PLANTS_5000 = List.of(STK_FAC_5000, STK_FAC_5001);
    /** MFG库存-2000/2002。 */
    public static final List<String> MFG_STK_PLANTS_2000 = List.of(STK_FAC_2000, STK_FAC_2002);
    /** MFG库存-1000。 */
    public static final List<String> MFG_STK_PLANTS_1000 = List.of(STK_FAC_1000);

    /** 生产工厂=1000/2000/2002：仅这些厂区（及 RD 配对 2001）参与库存。 */
    private static final Set<String> NARROW_PLAN_FACTORIES = Set.of(
            STK_FAC_1000, STK_FAC_2000, STK_FAC_2002);
    /** 生产工厂=3000/5000/5001/6000/7000 等：宽厂区集合（与业务规则表一致）。 */
    private static final Set<String> BROAD_PLAN_FACTORIES = Set.of(
            STK_FAC_3000, STK_FAC_5000, STK_FAC_5001, STK_FAC_6000, STK_FAC_7000);

    private static final List<String> NARROW_STOCK_PLANTS = List.of(
            STK_FAC_1000, STK_FAC_2000, STK_FAC_2001, STK_FAC_2002);
    private static final List<String> BROAD_STOCK_PLANTS = List.of(
            STK_FAC_1000, STK_FAC_2000, STK_FAC_2001, STK_FAC_2002,
            STK_FAC_3000, STK_FAC_5000, STK_FAC_5001, STK_FAC_6000, STK_FAC_7000);

    private BnOutLayout() {
    }

    /**
     * 按投产计划「生产工厂」决定分机种库存可取厂区。
     * 1000/2000/2002 → 窄集；3000/5000/5001/6000/7000 → 宽集；其它未识别默认宽集。
     */
    public static List<String> allowedStockPlants(String planFactory) {
        String f = normalizePlant(planFactory);
        if (f.isEmpty()) {
            return BROAD_STOCK_PLANTS;
        }
        if (NARROW_PLAN_FACTORIES.contains(f)) {
            return NARROW_STOCK_PLANTS;
        }
        if (BROAD_PLAN_FACTORIES.contains(f)) {
            return BROAD_STOCK_PLANTS;
        }
        return BROAD_STOCK_PLANTS;
    }

    /** 生产工厂为 1000/2000/2002 时，缺口公式不含 RD/MFG 的 5000 列（E/G）。 */
    public static boolean isNarrowPlanFactory(String planFactory) {
        String f = normalizePlant(planFactory);
        return !f.isEmpty() && NARROW_PLAN_FACTORIES.contains(f);
    }

    /** 列目标厂 ∩ 生产工厂允许厂。 */
    public static List<String> filterPlantsForPlan(String planFactory, List<String> columnPlants) {
        if (columnPlants == null || columnPlants.isEmpty()) {
            return List.of();
        }
        Set<String> allowed = new LinkedHashSet<>(allowedStockPlants(planFactory));
        List<String> out = new ArrayList<>();
        for (String p : columnPlants) {
            String n = normalizePlant(p);
            if (!n.isEmpty() && allowed.contains(n)) {
                out.add(n);
            }
        }
        return out;
    }

    public static String normalizePlant(String plant) {
        if (plant == null) {
            return "";
        }
        String t = plant.trim();
        if (t.endsWith(".0")) {
            t = t.substring(0, t.length() - 2);
        }
        // 去掉前导零以外的非数字噪声，保留纯数字厂码
        if (t.matches("\\d+(\\.\\d+)?")) {
            try {
                return String.valueOf((long) Double.parseDouble(t));
            } catch (NumberFormatException ignored) {
                return t;
            }
        }
        return t;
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

    /**
     * BOM/计划制程端 → 机种表组头。
     * <p>只归一化已知写法（PCBA / 504-* / COC / CB / CB-xxx / Module），其余制程（OB、BOSA、
     * 光学、包装…）原样保留——不能把未知值强行归成 CB，否则 OB 这类会错并到 CB 组里。</p>
     */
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
        if (isCbProcess(p)) {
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

    /** CB 制程：仅认 {@code CB} 本身或以 {@code CB-}/{@code CB_} 开头的写法（避免 CBO 等被误并）。 */
    public static boolean isCbProcess(String process) {
        if (process == null) {
            return false;
        }
        String p = process.trim();
        if (ITEM_CB.equalsIgnoreCase(p)) {
            return true;
        }
        String upper = p.toUpperCase(Locale.ROOT);
        return upper.startsWith("CB-") || upper.startsWith("CB_");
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

    /**
     * 机种 Sheet 制程组头行是否统一黄底。
     * <p>除 PCBA/COC/CB/BOSA/MODULE 这些标准制程外，OB 这类自定义制程同样要黄底，
     * 因此只要项目列有制程名就视为组头。</p>
     */
    public static boolean isProcGroupHeader(String planProc) {
        if (planProc == null || planProc.trim().isEmpty()) {
            return false;
        }
        return true;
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
            return ITEM_CB.equalsIgnoreCase(procKey) || procKey.toUpperCase(Locale.ROOT).startsWith("CB");
        }
        return false;
    }

    /** 分机种库存数值列（参与 gap / 边框）。 */
    public static List<Integer> modelStockQtyCols() {
        return Collections.unmodifiableList(Arrays.asList(
                COL_RD_STK_M5000, COL_RD_STK_M2000,
                COL_MFG_STK_M5000, COL_MFG_STK_M2000, COL_MFG_STK_M1000,
                COL_RD_STK, COL_RD_OPR, COL_RD_OPEN));
    }
}
