package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;

import java.time.Year;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * 机种产销汇总 Sheet 列/行布局。
 * <p>
 * 动态列：全部月 → Total → 备注 → 全部周（无左右空列）。
 * 固定列：项目信息（A–R，含 SM/MM、平台、大机种）+ 类别（S 列）。
 */
public final class ModelProdSalesLayout {

    /** 模板基线版本（用户确认满意的布局/样式，见 .cursor/rules/model-prod-sales-template-baseline.mdc） */
    public static final String TEMPLATE_BASELINE_VERSION = "2026-09-16-v4";

    /** 周分组标签行（Excel 第 10 行；1–9 行留空） */
    public static final int ROW_WEEK_GROUP = 10;

    /** 主表头行（Excel 第 11 行） */
    public static final int ROW_HEADER = 11;

    /** 数据区起始行（Excel 第 12 行） */
    public static final int ROW_DATA_START = 12;

    /**
     * 固定列数：A–R 项目信息 18 列 + S 类别 = 19（默认契约；运行时以库表头为准，见 {@link #fixedColCount()}）。
     */
    public static final int FIXED_COL_COUNT = 19;

    /** 默认视图固定列：至 PIC版本（R）；不含类别 */
    public static final int COL_CORE_END = 17;

    /** 「类别」列（0-based，Excel S 列）默认下标 */
    public static final int COL_ITEM = 18;

    /** 产销汇总 / 厂别表的类别列表头 */
    public static final String HEADER_CATEGORY = "类别";

    /** 是否为类别列 */
    public static boolean isCategoryHeader(String header) {
        return HEADER_CATEGORY.equals(header);
    }

    public static final int COL_DEPT = 0;
    public static final int COL_RATE = 1;
    public static final int COL_MASS_PC = 2;
    public static final int COL_PROJECT_NO = 3;
    public static final int COL_RD_PC = 4;
    public static final int COL_SM_MM = 5;
    public static final int COL_PLATFORM = 6;
    public static final int COL_MAJOR_MODEL = 7;
    public static final int COL_MODEL = 8;
    public static final int COL_CUSTOMER = 9;
    public static final int COL_CONFIG = 10;
    public static final int COL_LAST_MONTH_OPEN = 11;
    public static final int COL_WIP_MODULE = 12;
    public static final int COL_MODULE_STOCK = 13;
    public static final int COL_VIM_STOCK = 14;
    public static final int COL_OPEN_SALES_PC = 15;
    public static final int COL_TOTAL_YIELD = 16;
    public static final int COL_PIC_VERSION = 17;

    /** @deprecated 旧列名别名，指向新下标 */
    public static final int COL_PROJECT_CODE = COL_PROJECT_NO;
    /** @deprecated 旧列名别名 */
    public static final int COL_PIC_CATEGORY = COL_PIC_VERSION;
    /** @deprecated 厂区-DP 弱映射到量产PC */
    public static final int COL_PLANT_DP = COL_MASS_PC;

    /** 当前生成会话固定列数（已 install 库表头则跟库） */
    public static int fixedColCount() {
        return ModelProdSalesPlantColBind.currentOrDefault().fixedCount;
    }

    public static int colItem() {
        return ModelProdSalesPlantColBind.currentOrDefault().colItem;
    }

    public static int colCoreEnd() {
        return ModelProdSalesPlantColBind.currentOrDefault().colCoreEnd;
    }

    public static int colDept() {
        return ModelProdSalesPlantColBind.currentOrDefault().colDept;
    }

    public static int colMassPc() {
        return ModelProdSalesPlantColBind.currentOrDefault().colMassPc;
    }

    public static int colProjectNo() {
        return ModelProdSalesPlantColBind.currentOrDefault().colProjectNo;
    }

    public static int colRdPc() {
        return ModelProdSalesPlantColBind.currentOrDefault().colRdPc;
    }

    public static int colSmMm() {
        return ModelProdSalesPlantColBind.currentOrDefault().colSmMm;
    }

    public static int colPlatform() {
        return ModelProdSalesPlantColBind.currentOrDefault().colPlatform;
    }

    public static int colMajorModel() {
        return ModelProdSalesPlantColBind.currentOrDefault().colMajorModel;
    }

    public static int colModel() {
        return ModelProdSalesPlantColBind.currentOrDefault().colModel;
    }

    public static int colCustomer() {
        return ModelProdSalesPlantColBind.currentOrDefault().colCustomer;
    }

    public static int colConfig() {
        return ModelProdSalesPlantColBind.currentOrDefault().colConfig;
    }

    public static int colLastMonthOpen() {
        return ModelProdSalesPlantColBind.currentOrDefault().colLastMonthOpen;
    }

    public static int colWipModule() {
        return ModelProdSalesPlantColBind.currentOrDefault().colWipModule;
    }

    public static int colModuleStock() {
        return ModelProdSalesPlantColBind.currentOrDefault().colModuleStock;
    }

    public static int colVimStock() {
        return ModelProdSalesPlantColBind.currentOrDefault().colVimStock;
    }

    public static int colOpenSalesPo() {
        return ModelProdSalesPlantColBind.currentOrDefault().colOpenSalesPc;
    }

    public static int colPlantDp() {
        return ModelProdSalesPlantColBind.currentOrDefault().colPlantDp;
    }

    public static int colPicVersion() {
        return ModelProdSalesPlantColBind.currentOrDefault().colPicVersion;
    }

    /** 从库/回退表头自动绑定本线程列下标 */
    public static ModelProdSalesPlantColBind.Bound bindPlantColumns(String[] plantFixedHeaders) {
        return ModelProdSalesPlantColBind.install(plantFixedHeaders);
    }

    public static void clearPlantColumnBind() {
        ModelProdSalesPlantColBind.clear();
    }

    /** 默认视图不再隐藏固定列 */
    public static final int DEFAULT_HIDDEN_COL_END_ABCD = -1;
    public static final int DEFAULT_HIDDEN_COL_START_I = 19;
    public static final int DEFAULT_HIDDEN_COL_END_O = 18;

    /** 冻结：左侧至「类别」列（不含月区），上方至表头行（含） */
    public static final int DEFAULT_FREEZE_COL_SPLIT = FIXED_COL_COUNT;
    public static final int DEFAULT_FREEZE_ROW_SPLIT = ROW_HEADER;

    public static final int ROWS_PER_BLOCK = 8;

    /** 模板样例数据套数 */
    public static final int SAMPLE_BLOCK_COUNT = 3;
    public static final int WEEKS_PER_MONTH = 4;
    public static final int MONTHS_PER_YEAR = 12;
    /** 月后桥接：Total + 备注 */
    public static final int BRIDGE_COL_COUNT = 2;
    /** 月与 Total、备注与周之间不再插空列 */
    public static final int BRIDGE_SPACER_COUNT = 0;

    /** 最多生成几个年份的表头，防止列数过多 */
    public static final int MAX_YEARS = 6;

    /** 销售预测：近窗直引周格；远窗月/4 摊到周 */
    public static final int ITEM_SALES_FORECAST = 0;
    /** PMC回复出货：销售预测 + 业务分类=计划回复 */
    public static final int ITEM_PMC_REPLY = 1;
    /** 投产计划-DP：销售÷(光良率×模良率)×光学比例；光良率取 DP 周，模良率取销售周-|模周期|；汇总=SUM(厂别) */
    public static final int ITEM_DP_PLAN = 2;
    /** 瓶颈投产-物料：项目汇总瓶颈 × Optics 投产厂别比例（无周期/良率）；先周后月 */
    public static final int ITEM_BOTTLENECK_MATERIAL = 3;
    /** 瓶颈投产-光学产能：留空（手填/占位）；集团汇总据此算「投产-光学差异」 */
    public static final int ITEM_BOTTLENECK_OPTICAL_CAPACITY = 4;
    /** 模块投入：ROUND(源周瓶颈 × 源周光良率, 0) × 落点周拆分比例。不跨 min(光%,模%) 落 |光周期|；跨 max(0,模%−光%) 落下一周。模整行没有则按 0% 写在光制程周期 */
    public static final int ITEM_MODULE_INPUT = 5;
    /** 模块-产能：留空 */
    public static final int ITEM_MODULE_CAPACITY = 6;
    /** 模块产出：源周模块投入 × 源周 Module良率（|Module 周期| 定源周） */
    public static final int ITEM_MODULE_OUTPUT = 7;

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

    /**
     * 固定表头：A–R 项目信息，S=类别。
     */
    public static final String[] FIXED_HEADERS = {
            "部门", "速率", "量产PC", "项目号", "RD/智禾 PC",
            "SM/MM", "平台", "大机种", "机种-DP/MRP", "客户", "配置",
            "上月未开工单", "WIP(换算成模块产出)",
            "Module 库存", "VIM库存", "未清销售PO", "Total良率", "PIC版本",
            HEADER_CATEGORY
    };


    public static final String[] BRIDGE_HEADERS = {
            "Total", "备注"
    };

    public static final String[] ITEM_LABELS = {
            "销售预测", "PMC回复出货", "投产计划-DP", "瓶颈投产-物料", "瓶颈投产-光学产能",
            "模块投入", "模块-产能", "模块产出"
    };

    /**
     * 集团汇总相对标准厂别布局：顶部 Total 多插 2 行差异后，
     * 周分组 / 主表头 / 数据区整体下移的行数。
     */
    public static final int GROUP_SUMMARY_TOP_EXTRA_ROWS = 2;

    /** 集团汇总周分组行（0-based） */
    public static int groupSummaryWeekGroupRow0() {
        return ROW_WEEK_GROUP - 1 + GROUP_SUMMARY_TOP_EXTRA_ROWS;
    }

    /** 集团汇总主表头行（0-based） */
    public static int groupSummaryHeaderRow0() {
        return ROW_HEADER - 1 + GROUP_SUMMARY_TOP_EXTRA_ROWS;
    }

    /** 集团汇总数据区起始行（0-based） */
    public static int groupSummaryDataStartRow0() {
        return ROW_DATA_START - 1 + GROUP_SUMMARY_TOP_EXTRA_ROWS;
    }

    /** 集团汇总：投产-光学差异 = 光学产能 − 物料（插在模块投入前） */
    public static final String ITEM_LABEL_OPTICAL_DIFF = "投产-光学差异";

    /** 集团汇总：投产-模块差异 = 模块-产能 − 模块投入（插在模块产出前） */
    public static final String ITEM_LABEL_MODULE_DIFF = "投产-模块差异";

    /** 集团汇总每套行数 = 八项 + 光学差异 + 模块差异 */
    public static final int GROUP_ROWS_PER_BLOCK = ROWS_PER_BLOCK + 2;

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
        return ModelProdSalesHeaderCatalog.plantFixedCount() + totalDynamicCols(years);
    }

    public static ModelProdSalesColumnMap columnMap(List<Integer> years) {
        return new ModelProdSalesColumnMap(years);
    }

    /** 月/周分组标签，如 Jan-26（周区上一行分组仍用此格式） */
    public static String periodLabel(int year, int month) {
        int yy = year % 100;
        return MONTH_ABBR[month - 1] + "-" + String.format(Locale.ROOT, "%02d", yy);
    }

    /** 月列表头：YYYY-MM（如 2026-01） */
    public static String monthHeaderText(int year, int month) {
        return String.format(Locale.ROOT, "%04d-%02d", year, month);
    }

    /**
     * 产销表固定列取值：按规范名；「量产PC」兼容旧键「厂区-DP」。
     */
    public static String resolveFixedFieldValue(java.util.Map<String, String> fields, String header) {
        if (fields == null || header == null || header.isEmpty()) {
            return null;
        }
        String canon = ModelProdSalesConstants.canonicalFixedHeader(header);
        String v = ModelProdSalesConstants.fixedFieldValue(fields, canon);
        return v == null || v.isEmpty() ? null : v;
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
