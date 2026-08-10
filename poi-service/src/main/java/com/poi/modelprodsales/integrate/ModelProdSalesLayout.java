package com.poi.modelprodsales.integrate;

import java.time.Year;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * 机种产销汇总 Sheet 列/行布局。
 * <p>
 * 动态列：全部月 → 空列 → 桥接四列 → 空列 → 全部周。
 */
public final class ModelProdSalesLayout {

    /** 模板基线版本（用户确认满意的布局/样式，见 .cursor/rules/model-prod-sales-template-baseline.mdc） */
    public static final String TEMPLATE_BASELINE_VERSION = "2026-07-22-v2";

    /** 周分组标签行（Excel 第 2 行） */
    public static final int ROW_WEEK_GROUP = 2;

    /** 主表头行（Excel 第 3 行） */
    public static final int ROW_HEADER = 3;

    public static final int ROW_DATA_START = 4;

    public static final int FIXED_COL_COUNT = 13;

    /** 默认视图固定列：厂区-DP～PIC分类（含）；不含业务分类 */
    public static final int COL_CORE_END = 11;

    /** 扩展固定列区间（新表头暂无折叠扩展区，保留常量兼容） */
    public static final int COL_EXTENDED_START = 13;
    public static final int COL_EXTENDED_END = 12;

    /** 「项」列（0-based，M 列） */
    public static final int COL_ITEM = 12;

    public static final int COL_PLANT_DP = 0;
    public static final int COL_CUSTOMER = 1;
    public static final int COL_COUNTRY = 2;
    public static final int COL_SERIES = 3;
    public static final int COL_MODEL = 4;
    public static final int COL_VERSION = 5;
    public static final int COL_MAJOR_MODEL = 6;
    public static final int COL_PROJECT_CODE = 7;
    public static final int COL_SM_MM = 8;
    public static final int COL_PLATFORM = 9;
    public static final int COL_CONFIG = 10;
    public static final int COL_PIC_CATEGORY = 11;

    /** 默认视图不再隐藏固定列 */
    public static final int DEFAULT_HIDDEN_COL_END_ABCD = -1;
    public static final int DEFAULT_HIDDEN_COL_START_I = 13;
    public static final int DEFAULT_HIDDEN_COL_END_O = 12;

    /** 冻结：左侧至「项」列（不含月区），上方至第 3 行表头（含） */
    public static final int DEFAULT_FREEZE_COL_SPLIT = FIXED_COL_COUNT;
    public static final int DEFAULT_FREEZE_ROW_SPLIT = ROW_HEADER;

    public static final int ROWS_PER_BLOCK = 8;

    /** 模板样例数据套数 */
    public static final int SAMPLE_BLOCK_COUNT = 3;
    public static final int WEEKS_PER_MONTH = 4;
    public static final int MONTHS_PER_YEAR = 12;
    public static final int BRIDGE_COL_COUNT = 4;
    public static final int BRIDGE_SPACER_COUNT = 1;

    /** 最多生成几个年份的表头，防止列数过多 */
    public static final int MAX_YEARS = 6;

    /** 销售预测：近窗直引周格；远窗月/4 摊到周 */
    public static final int ITEM_SALES_FORECAST = 0;
    /** PMC回复出货：销售预测 + 业务分类=计划回复 */
    public static final int ITEM_PMC_REPLY = 1;
    /** 投产计划-DP：厂别=销售/(良率)×光学比例；产销汇总=SUM(产销xxxx)；总周期=|光学|+|模块| 往前推 */
    public static final int ITEM_DP_PLAN = 2;
    /** 瓶颈投产-物料：项目汇总瓶颈 × Optics 投产厂别比例（无周期/良率）；先周后月 */
    public static final int ITEM_BOTTLENECK_MATERIAL = 3;
    /** 瓶颈投产-光学产能：留空 */
    public static final int ITEM_BOTTLENECK_OPTICAL_CAPACITY = 4;
    /** 模块投入：汇总瓶颈 × Optics良率 × Module 投产厂别比例，按 |Optics 周期| 往前取源（填 4 或 -4 同义）；跨厂缺厂可再延 1 周；先周后月 */
    public static final int ITEM_MODULE_INPUT = 5;
    /** 模块-产能：留空 */
    public static final int ITEM_MODULE_CAPACITY = 6;
    /** 模块产出：本表模块投入 × Module良率，按 |Module 周期| 往前取源（填正负同义）；先周后月 */
    public static final int ITEM_MODULE_OUTPUT = 7;

    /** 已废弃：旧表头 Total良率列，新表头无此列 */
    public static final int COL_TOTAL_YIELD = -1;

    /**
     * 跨厂别制程额外周数（旧方案，已废弃）。
     * 现网跨厂改由「临时光学产出 vs 模块投入」比较后，缺厂模块投入再延 1 周；本常量保持 0。
     */
    public static final int CROSS_PLANT_EXTRA_WEEKS = 0;

    /**
     * 模块投入/产出：源周下标 = 当前周下标 + 本值。
     * 周期取绝对值，方向固定为往前取源（当前周看更早的周），故填 {@code 4} 与 {@code -4} 效果相同。
     * 例：|周期|=4，12 月瓶颈 → 落在约次年 1 月的模块投入格。
     */
    public static int moduleSourceWeekShift(int signedCycleWeeks) {
        return -Math.abs(signedCycleWeeks);
    }

    private static final String[] MONTH_ABBR = {
            "Jan", "Feb", "Mar", "Apr", "May", "Jun",
            "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
    };

    public static final String[] FIXED_HEADERS = {
            "厂区-DP", "客户", "国别", "系列", "机种", "版本", "大机种",
            "项目代码", "SM/MM", "平台", "配置", "PIC分类", "项"
    };

    public static final String[] BRIDGE_HEADERS = {
            "Total", "产出与回复差异", "WIP+投产*良率与产出差异", "备注"
    };

    public static final String[] ITEM_LABELS = {
            "销售预测", "PMC回复出货", "投产计划-DP", "瓶颈投产-物料", "瓶颈投产-光学产能",
            "模块投入", "模块-产能", "模块产出"
    };

    private ModelProdSalesLayout() {
    }

    /** 生成产销表导出时的月版本锚点（用于折叠往前一年周/月列）；线程内有效。 */
    private static final ThreadLocal<java.time.YearMonth> PERIOD_ANCHOR = new ThreadLocal<>();

    public static void setPeriodAnchor(java.time.YearMonth periodYm) {
        PERIOD_ANCHOR.set(periodYm);
    }

    public static void clearPeriodAnchor() {
        PERIOD_ANCHOR.remove();
    }

    public static java.time.YearMonth periodAnchor() {
        return PERIOD_ANCHOR.get();
    }

    public static List<Integer> defaultYears() {
        int y = Year.now().getValue();
        return Arrays.asList(y, y + 1);
    }

    public static List<Integer> parseYears(String yearsParam) {
        if (yearsParam == null || yearsParam.trim().isEmpty()) {
            return defaultYears();
        }
        List<Integer> out = new ArrayList<>();
        for (String part : yearsParam.split("[,，\\s]+")) {
            String t = part.trim();
            if (t.isEmpty()) {
                continue;
            }
            try {
                int y = Integer.parseInt(t);
                if (y >= 2000 && y <= 2100 && !out.contains(y)) {
                    out.add(y);
                }
            } catch (NumberFormatException ignored) {
                // skip
            }
        }
        if (out.isEmpty()) {
            return defaultYears();
        }
        Collections.sort(out);
        if (out.size() > MAX_YEARS) {
            return new ArrayList<>(out.subList(0, MAX_YEARS));
        }
        return out;
    }

    public static int monthCount(List<Integer> years) {
        return years.size() * MONTHS_PER_YEAR;
    }

    public static int weekCount(List<Integer> years) {
        return years.size() * MONTHS_PER_YEAR * WEEKS_PER_MONTH;
    }

    public static int bridgeBlockColCount() {
        return BRIDGE_SPACER_COUNT + BRIDGE_COL_COUNT + BRIDGE_SPACER_COUNT;
    }

    public static int totalDynamicCols(List<Integer> years) {
        return monthCount(years) + bridgeBlockColCount() + weekCount(years);
    }

    public static int totalColCount(List<Integer> years) {
        return FIXED_COL_COUNT + totalDynamicCols(years);
    }

    public static ModelProdSalesColumnMap columnMap(List<Integer> years) {
        return new ModelProdSalesColumnMap(years);
    }

    /** 月/周分组标签，如 Jan-26 */
    public static String periodLabel(int year, int month) {
        int yy = year % 100;
        return MONTH_ABBR[month - 1] + "-" + String.format(Locale.ROOT, "%02d", yy);
    }

    public static String monthHeaderText(int year, int month) {
        return periodLabel(year, month);
    }

    public static String weekHeaderText(int year, int month, int weekIndex) {
        return (year % 100) + "/" + month + "/" + weekDay(weekIndex);
    }

    public static int weekDay(int weekIndex) {
        switch (weekIndex) {
            case 0:
                return 1;
            case 1:
                return 8;
            case 2:
                return 15;
            case 3:
                return 22;
            default:
                throw new IllegalArgumentException("非法周序号: " + weekIndex);
        }
    }

    public static int yearIndex(List<Integer> years, int year) {
        return years.indexOf(year);
    }

    /** 默认导出是否隐藏该固定列（新表头默认全部可见） */
    public static boolean isDefaultHiddenFixedCol(int col0) {
        return false;
    }
}
