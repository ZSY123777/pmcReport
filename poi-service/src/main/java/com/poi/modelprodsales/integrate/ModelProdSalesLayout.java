package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;
import com.poi.modelprodsales.ModelProdSalesHeaderNames;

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
 * 固定列：项目信息（A–S，含总生产周期、PIC版本）+ 类别（T 列）。
 */
public final class ModelProdSalesLayout {

    /** 模板基线版本（用户确认满意的布局/样式，见 .cursor/rules/model-prod-sales-template-baseline.mdc） */
    public static final String TEMPLATE_BASELINE_VERSION = "2026-09-16-v4";

    /**
     * 对账行（Excel 第 38 行）。
     * 第 1 行是表头副本。第 2～7 行是部门「集团」的 6 个类别。
     * 第 8～17 行量产、第 18～27 行 RD、第 28～37 行智禾，各 10 个类别。
     */
    public static final int ROW_RECONCILE = 38;

    /** 周分组标签行（Excel 第 39 行） */
    public static final int ROW_WEEK_GROUP = 39;

    /** 主表头行（Excel 第 40 行） */
    public static final int ROW_HEADER = 40;

    /** 数据区起始行（Excel 第 41 行） */
    public static final int ROW_DATA_START = 41;

    /** 对账行。没改配置时是第 38 行；改了上部 Total 后按块的行数算。 */
    public static int rowReconcile() {
        return com.poi.modelprodsales.ModelProdSalesTopLayout.current().reconcileExcel();
    }

    public static int rowWeekGroup() {
        return com.poi.modelprodsales.ModelProdSalesTopLayout.current().weekGroupExcel();
    }

    public static int rowHeader() {
        return com.poi.modelprodsales.ModelProdSalesTopLayout.current().headerExcel();
    }

    public static int rowDataStart() {
        return com.poi.modelprodsales.ModelProdSalesTopLayout.current().dataStartExcel();
    }

    public static String[] activeGroupLabels() {
        return com.poi.modelprodsales.ModelProdSalesTopLayout.current().groupLabels();
    }

    public static String[] activeDeptNames() {
        return com.poi.modelprodsales.ModelProdSalesTopLayout.current().deptNames();
    }

    public static String[] activeDeptLabels() {
        return com.poi.modelprodsales.ModelProdSalesTopLayout.current().deptLabels();
    }

    /**
     * 固定列数：A–S 项目信息 19 列（含总生产周期、PIC版本）+ T 类别 = 20。倍数只在「项目」表，不在厂别、汇总、集团汇总。
     * 运行时以库表头为准，见 {@link #fixedColCount()}。
     */
    public static final int FIXED_COL_COUNT = 20;

    /** 默认视图固定列：至 PIC版本（S）；不含类别 */
    public static final int COL_CORE_END = 18;

    /** 「类别」列（0-based，Excel T 列）默认下标 */
    public static final int COL_ITEM = 19;

    /** 产销汇总 / 厂别表的类别列表头 */
    public static final String HEADER_CATEGORY = "类别";

    /** 是否为类别列。改名后仍按表头对照认。 */
    public static boolean isCategoryHeader(String header) {
        return ModelProdSalesHeaderNames.same(HEADER_CATEGORY, header);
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
    /** 总生产周期，紧挨 PIC版本左侧。只占列，不写计算公式。 */
    public static final int COL_TOTAL_CYCLE = 17;
    public static final int COL_PIC_VERSION = 18;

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
    public static final int DEFAULT_HIDDEN_COL_START_I = 20;
    public static final int DEFAULT_HIDDEN_COL_END_O = 19;

    /** 冻结：左侧至「类别」列（不含月区），上方至表头行（含） */
    public static final int DEFAULT_FREEZE_COL_SPLIT = FIXED_COL_COUNT;
    public static final int DEFAULT_FREEZE_ROW_SPLIT = ROW_HEADER;

    /** 分厂套行数。与集团套行数各自写死，不要互相加减。 */
    public static final int ROWS_PER_BLOCK = 10;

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
    /** PMC回复出货：分厂月格手填不锁，周格置灰锁定；其它分类反过来。汇总仍按厂别月相加 */
    public static final int ITEM_PMC_REPLY = 1;
    /** 投产计划-DP：销售÷(光良率×模良率)×光学比例；光良率取 DP 周，模良率取销售周-|模周期|；汇总=SUM(厂别) */
    public static final int ITEM_DP_PLAN = 2;
    /** 瓶颈投产-物料：项目汇总瓶颈 × Optics 投产厂别比例（无周期/良率）；先周后月 */
    public static final int ITEM_BOTTLENECK_MATERIAL = 3;
    /** 瓶颈投产-产能：留空（手填/占位）；光学差异用它减物料 */
    public static final int ITEM_BOTTLENECK_OPTICAL_CAPACITY = 4;
    /** 投产-光学差异：瓶颈投产-产能 − 瓶颈投产-物料 */
    public static final int ITEM_OPTICAL_DIFF = 5;
    /** 模块投入：ROUND(源周瓶颈 × 源周光良率, 0) × 落点周拆分比例。不跨 min(光%,模%) 落 |光周期|；跨 max(0,模%−光%) 落下一周。模整行没有则按 0% 写在光制程周期 */
    public static final int ITEM_MODULE_INPUT = 6;
    /** 模块-产能：留空 */
    public static final int ITEM_MODULE_CAPACITY = 7;
    /** 投产-模块差异：模块-产能 − 模块投入 */
    public static final int ITEM_MODULE_DIFF = 8;
    /** 模块产出：源周模块投入 × 源周 Module良率（|Module 周期| 定源周） */
    public static final int ITEM_MODULE_OUTPUT = 9;

    /** 集团套内光学差异行。不从分厂下标推导。 */
    public static final int GROUP_SUITE_MATERIAL = 3;
    public static final int GROUP_SUITE_OPTICAL_CAPACITY = 4;
    public static final int GROUP_SUITE_OPTICAL_DIFF = 5;
    public static final int GROUP_SUITE_MODULE_INPUT = 6;
    public static final int GROUP_SUITE_MODULE_CAPACITY = 7;
    public static final int GROUP_SUITE_MODULE_DIFF = 8;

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
     * 固定表头：A–S 项目信息（含总生产周期，不含倍数），T=类别。倍数只写在「项目」表。
     */
    public static final String[] FIXED_HEADERS = {
            "部门", "速率", "量产PC", "项目号", "RD/智禾 PC",
            "SM/MM", "平台", "大机种", "机种-DP/MRP", "客户", "配置",
            "上月未开工单", "WIP(换算成模块产出)",
            "Module 库存", "VIM库存", "未清销售PO", "Total良率", "总生产周期", "PIC版本",
            HEADER_CATEGORY
    };


    public static final String[] BRIDGE_HEADERS = {
            "Total", "备注"
    };

    /** 分厂套业务类别。集团套、集团 Total、部门 Total 不得引用这个数组。 */
    public static final String[] PLANT_SUITE_LABELS = {
            "销售预测", "PMC回复出货", "投产计划-DP", "瓶颈投产-物料", "瓶颈投产-产能",
            "投产-光学差异", "模块投入", "模块-产能", "投产-模块差异", "模块产出"
    };

    /** 旧名字，只指向分厂套。 */
    public static final String[] ITEM_LABELS = PLANT_SUITE_LABELS;

    /** 集团汇总套业务类别。单独一份，不从分厂套拷贝，也不按行数相加。 */
    public static final String[] GROUP_SUITE_LABELS = {
            "销售预测", "PMC回复出货", "投产计划-DP", "瓶颈投产-物料", "瓶颈投产-产能",
            "投产-光学差异", "模块投入", "模块-产能", "投产-模块差异", "模块产出"
    };

    /** 上部第一块：部门「集团」。只有这 6 个类别，数量是下面三块同类别相加。 */
    public static final String[] GROUP_TOTAL_LABELS = {
            "销售预测", "PMC回复出货", "投产计划-DP", "瓶颈投产-物料", "瓶颈投产-产能",
            "模块产出"
    };

    /** 上部后三块的类别。与套内文字相同，但是单独一份。 */
    public static final String[] DEPT_TOTAL_LABELS = {
            "销售预测", "PMC回复出货", "投产计划-DP", "瓶颈投产-物料", "瓶颈投产-产能",
            "投产-光学差异", "模块投入", "模块-产能", "投产-模块差异", "模块产出"
    };

    /** 后三块部门，固定这三个，不从数据里发现。 */
    public static final String[] DEPT_TOTAL_NAMES = {"量产", "RD", "智禾"};

    public static final String GROUP_TOTAL_DEPT = "集团";

    /**
     * 集团汇总上部与分厂一样先写四块 Total，不再为差异行额外下移。
     */
    public static final int GROUP_SUMMARY_TOP_EXTRA_ROWS = 0;

    /** 集团汇总周分组行（0-based） */
    public static int groupSummaryWeekGroupRow0() {
        return rowWeekGroup() - 1 + GROUP_SUMMARY_TOP_EXTRA_ROWS;
    }

    /** 集团汇总主表头行（0-based） */
    public static int groupSummaryHeaderRow0() {
        return rowHeader() - 1 + GROUP_SUMMARY_TOP_EXTRA_ROWS;
    }

    /** 集团汇总数据区起始行（0-based） */
    public static int groupSummaryDataStartRow0() {
        return rowDataStart() - 1 + GROUP_SUMMARY_TOP_EXTRA_ROWS;
    }

    /** 集团汇总：投产-光学差异 = 光学产能 − 物料（插在模块投入前） */
    public static final String ITEM_LABEL_OPTICAL_DIFF = "投产-光学差异";

    /** 集团汇总：投产-模块差异 = 模块-产能 − 模块投入（插在模块产出前） */
    public static final String ITEM_LABEL_MODULE_DIFF = "投产-模块差异";

    /** 集团汇总每套行数。单独写死，不要写成「分厂行数 + 2」。 */
    public static final int GROUP_ROWS_PER_BLOCK = 10;

    /** 集团汇总用集团套类别，其它表用分厂套类别。 */
    public static String[] blockLabels(String sheetName) {
        if (ModelProdSalesConstants.isGroupSummarySheetName(sheetName)) {
            return GROUP_SUITE_LABELS;
        }
        return PLANT_SUITE_LABELS;
    }

    public static int blockRows(String sheetName) {
        return blockLabels(sheetName).length;
    }

    public static boolean isSuiteDiffItem(int itemIdx) {
        return itemIdx == ITEM_OPTICAL_DIFF || itemIdx == ITEM_MODULE_DIFF;
    }

    /** 类别文字是两行差异之一。分厂、集团、上部 Total 都用这个判断。 */
    public static boolean isSuiteDiffLabel(String category) {
        if (category == null) {
            return false;
        }
        String text = category.trim();
        return ITEM_LABEL_OPTICAL_DIFF.equals(text) || ITEM_LABEL_MODULE_DIFF.equals(text);
    }

    /**
     * 上部 Total 的强调色按类别文字，不按块内第几行。
     * 部门和部门的类别可以不同，不能再拿套内下标去套。
     */
    public static boolean upperTotalAccent(String category) {
        if (category == null) {
            return false;
        }
        String text = category.trim();
        return ITEM_LABEL_OPTICAL_DIFF.equals(text)
                || "模块投入".equals(text)
                || "模块-产能".equals(text)
                || ITEM_LABEL_MODULE_DIFF.equals(text)
                || "模块产出".equals(text);
    }

    /** 差异行和模块三段用强调色。 */
    public static boolean suiteRowAccent(int itemIdx) {
        return itemIdx >= ITEM_MODULE_INPUT || isSuiteDiffItem(itemIdx);
    }

    /** 差异行被减数下标。不是差异行时返回 -1。 */
    public static int suiteDiffMinuend(int itemIdx) {
        if (itemIdx == ITEM_OPTICAL_DIFF) {
            return ITEM_BOTTLENECK_OPTICAL_CAPACITY;
        }
        if (itemIdx == ITEM_MODULE_DIFF) {
            return ITEM_MODULE_CAPACITY;
        }
        return -1;
    }

    /** 差异行减数下标。不是差异行时返回 -1。 */
    public static int suiteDiffSubtrahend(int itemIdx) {
        if (itemIdx == ITEM_OPTICAL_DIFF) {
            return ITEM_BOTTLENECK_MATERIAL;
        }
        if (itemIdx == ITEM_MODULE_DIFF) {
            return ITEM_MODULE_INPUT;
        }
        return -1;
    }

    static {
        if (ROWS_PER_BLOCK != PLANT_SUITE_LABELS.length
                || GROUP_ROWS_PER_BLOCK != GROUP_SUITE_LABELS.length
                || ROW_RECONCILE != 2 + GROUP_TOTAL_LABELS.length
                + DEPT_TOTAL_LABELS.length * DEPT_TOTAL_NAMES.length) {
            throw new ExceptionInInitializerError("产销行布局与类别列表不一致");
        }
    }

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
