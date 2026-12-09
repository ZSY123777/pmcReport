package com.poi.modelprodsales;

import java.util.Locale;

/**
 * 机种产销数据表 — 常量
 */
public final class ModelProdSalesConstants {

    private ModelProdSalesConstants() {
    }

    /**
     * 月集成最终名（个人产销数据叠加后的项目级源表，表头/组合同「产销数据」）。
     * 厂别 Sheet（如「1000」）公式直链此 Sheet。
     */
    public static final String PROJECT_SUMMARY_SHEET_NAME = "项目";

    /** 历史名；读旧文件时与 {@link #PROJECT_SUMMARY_SHEET_NAME} 等价 */
    public static final String PROJECT_SUMMARY_SHEET_NAME_LEGACY = "项目汇总";

    /** 是否为项目级源表（含历史名「项目汇总」） */
    public static boolean isProjectSummarySheetName(String name) {
        if (name == null) {
            return false;
        }
        String t = name.trim();
        return PROJECT_SUMMARY_SHEET_NAME.equals(t) || PROJECT_SUMMARY_SHEET_NAME_LEGACY.equals(t);
    }

    /** 查找项目级源表（优先「项目」，兼容「项目汇总」） */
    public static org.apache.poi.ss.usermodel.Sheet findProjectSummarySheet(
            org.apache.poi.ss.usermodel.Workbook wb) {
        if (wb == null) {
            return null;
        }
        org.apache.poi.ss.usermodel.Sheet s = wb.getSheet(PROJECT_SUMMARY_SHEET_NAME);
        return s != null ? s : wb.getSheet(PROJECT_SUMMARY_SHEET_NAME_LEGACY);
    }

    public static int findProjectSummarySheetIndex(org.apache.poi.ss.usermodel.Workbook wb) {
        if (wb == null) {
            return -1;
        }
        int i = wb.getSheetIndex(PROJECT_SUMMARY_SHEET_NAME);
        return i >= 0 ? i : wb.getSheetIndex(PROJECT_SUMMARY_SHEET_NAME_LEGACY);
    }

    /**
     * 厂别加总表：同产品套各项 = 各厂别 Sheet（1000/2000…）对应格相加。
     */
    public static final String SUMMARY_SHEET_NAME = "汇总";

    /** 集团汇总：在「汇总」基础上多插「投产-模块差异」 */
    public static final String GROUP_SUMMARY_SHEET_NAME = "集团汇总";

    /** @deprecated 历史 Sheet 名，读取时与 {@link #SUMMARY_SHEET_NAME} 等价 */
    public static final String SUMMARY_SHEET_NAME_LEGACY = "产销汇总";

    /** 投产厂区主数据 Sheet */
    public static final String SHEET_PLANT_MASTER = "投产厂区";

    /** 比例列：总需求行不参与分 Sheet */
    public static final String RATIO_TOTAL_DEMAND = "总需求";

    public static final String RATIO_HEADER = "比例";

    /**
     * 历史厂别 Sheet 名前缀（如 产销1000）。
     * 新生成仅用厂别号本身（1000、5000…），见 {@link #plantOutputSheetName}。
     */
    public static final String OUTPUT_SHEET_PREFIX_LEGACY = "产销";

    /**
     * 误用过的合并 Sheet 名（裁剪时删除，最终只保留厂别号 Sheet）。
     */
    public static final String[] LEGACY_COMBINED_PLANT_SHEETS = {"产销", "产销+厂别"};

    /**
     * 项目信息列（主数据 / 产品唯一键，含倍数）。
     * 「总生产周期」在 PIC版本前，先占列，不写计算公式。
     * 厂别、汇总、集团汇总不写「倍数」，类别紧跟 PIC版本。见 {@link com.poi.modelprodsales.integrate.ModelProdSalesLayout#FIXED_HEADERS}。
     */
    public static final String[] PROJECT_INFO_HEADERS = {
            "部门", "速率", "量产PC", "项目号", "RD/智禾 PC",
            "SM/MM", "平台", "大机种", "机种-DP/MRP", "客户", "配置",
            "上月未开工单", "WIP(换算成模块产出)",
            "Module 库存", "VIM库存", "未清销售PO", "Total良率", "总生产周期", "PIC版本", "倍数"
    };

    /**
     * 产品唯一键 = 全部项目信息列（与 {@link #MASTER_DATA_HEADERS} 一致）。
     * 仅作身份标识；填写项目信息 / 主数据汇总 / 产销表叠套均<strong>不按此键去重合并</strong>。
     * 页面输入多少有内容的行，就保存多少套；内容完全相同也各自成套。
     */
    public static final String[] PRODUCT_UNIQUE_KEY_HEADERS = PROJECT_INFO_HEADERS;

    /**
     * 固定列表头归一：旧「厂区-DP」→「量产PC」；其余原样。
     * <p>项目信息改版后 A 列已是「部门」，勿再把厂区语义绑死在 A。</p>
     */
    public static String canonicalFixedHeader(String header) {
        return ModelProdSalesHeaderNames.canonical(header);
    }

    /** 取固定列值：当前名优先，旧表头名按对照表归到当前名。 */
    public static String fixedFieldValue(java.util.Map<String, String> fields, String canonicalHeader) {
        if (fields == null || canonicalHeader == null) {
            return "";
        }
        String want = canonicalFixedHeader(canonicalHeader);
        if (want == null) {
            return "";
        }
        String direct = fields.get(want);
        if (direct != null && !direct.isEmpty()) {
            return direct;
        }
        String raw = fields.get(canonicalHeader);
        if (raw != null && !raw.isEmpty()) {
            return raw;
        }
        for (java.util.Map.Entry<String, String> entry : fields.entrySet()) {
            if (entry.getKey() == null || !ModelProdSalesHeaderNames.same(want, entry.getKey())) {
                continue;
            }
            String value = entry.getValue();
            if (value != null && !value.isEmpty()) {
                return value;
            }
        }
        return direct != null ? direct : "";
    }

    /** 在表头列映射中查找列下标：当前名，以及对照到这个当前名的旧表头。 */
    public static Integer findHeaderCol(java.util.Map<String, Integer> colByHeader, String canonicalHeader) {
        if (colByHeader == null || canonicalHeader == null) {
            return null;
        }
        String want = canonicalFixedHeader(canonicalHeader);
        if (want == null) {
            return null;
        }
        Integer direct = colByHeader.get(want);
        if (direct != null) {
            return direct;
        }
        Integer raw = colByHeader.get(canonicalHeader);
        if (raw != null) {
            return raw;
        }
        for (java.util.Map.Entry<String, Integer> entry : colByHeader.entrySet()) {
            if (entry.getKey() != null && want.equals(canonicalFixedHeader(entry.getKey()))) {
                return entry.getValue();
            }
        }
        return null;
    }

    /**
     * 「大机种」列；旧表无此列时回退到「机种-DP/MRP」（与历史 majorCol=modelCol 兼容）。
     */
    public static Integer resolveMajorModelCol(java.util.Map<String, Integer> colByHeader,
                                               Integer modelColFallback) {
        Integer major = findHeaderCol(colByHeader, "大机种");
        if (major != null) {
            return major;
        }
        return modelColFallback;
    }

    /** 销售预测源 Sheet（月数据公式引用） */
    public static final String SHEET_SALES_FORECAST = "销售预测";

    /** 良率 + 制程周期源 Sheet（投产计划-DP 周除数） */
    public static final String SHEET_YIELD_CYCLE = "良率+生产周期";

    /** 公共数据区常用源 Sheet（按 Sheet 名覆盖存储） */
    public static final String SHEET_PCS_DP_DETAIL = "PCS_DP_DETAIL";

    /**
     * 公共区固定坑位（顺序 = 坑位号）。
     * 1=PCS_DP_DETAIL（匹配用）；2=5001（原样透传，汇总时置末尾、无公式联系）。
     */
    public static final String SHEET_PUBLIC_5001 = "5001";

    /** 生成表末尾的部门+速率顺序，供「按映射排序整组数据」宏读取。 */
    public static final String SHEET_SORT_MAP = "排序映射";

    public static final String[] PUBLIC_SHEET_SLOTS = {
            SHEET_PCS_DP_DETAIL,
            SHEET_PUBLIC_5001
    };

    /** 坑位 5001 下载模板占位表头（上传内容不校验、不参与公式） */
    public static final String[] PUBLIC_5001_HEADERS = {
            "说明"
    };

    /** 坑位 PCS_DP_DETAIL 上传模板表头 */
    public static final String[] PCS_DP_DETAIL_HEADERS = {
            "业务分类", "厂区", "客户", "国别", "系列", "机种",
            "光源类型", "模块类型", "项目号", "项目描述", "版本", "状态",
            "应用场景", "备注"
    };

    /** 项目信息模板 Sheet（步骤 2；Sheet 名历史兼容「主数据模板」） */
    public static final String SHEET_MASTER_DATA = "主数据模板";

    /** 项目信息上传模板表头（非日期）；同时即产品唯一键列全集 */
    public static final String[] MASTER_DATA_HEADERS = PROJECT_INFO_HEADERS;

    /**
     * 产销数据模板固定表头（第 14 行）：项目信息 + 「类别」。
     * 旧表这一列写「业务分类」，读入时仍对照到「类别」。
     */
    public static final String[] DATE_TEMPLATE_FIXED_HEADERS = {
            "部门", "速率", "量产PC", "项目号", "RD/智禾 PC",
            "SM/MM", "平台", "大机种", "机种-DP/MRP", "客户", "配置",
            "上月未开工单", "WIP(换算成模块产出)",
            "Module 库存", "VIM库存", "未清销售PO", "Total良率", "总生产周期", "PIC版本",
            "倍数",
            "类别"
    };

    /** 日期模板中项目信息合并列（不含业务分类） */
    public static final int DATE_TEMPLATE_MERGE_COL_END = PROJECT_INFO_HEADERS.length - 1;

    /**
     * 产销数据模板表头所在 Excel 行号（1-based）。
     * 上方留空 12 行，第 13 行为分组行，第 14 行为表头。
     */
    public static final int DATE_TEMPLATE_HEADER_ROW = 14;

    /**
     * 默认投产/销售预测厂别号（种子 / 库空兜底）。
     * <p>运行时请用 {@link #activeSalesForecastPlantIds()}（读产销配置表）。
     * 勿与透传公共坑位「5001」混淆。</p>
     */
    public static final String[] SALES_FORECAST_PLANT_IDS = {
            "1000", "2000", "5000", "6000", "7000", "8000"
    };

    /** 单测注入厂别（中文名或数字）。生产路径不要调用；传 null 恢复。 */
    private static volatile String[] plantIdsOverride;

    public static void usePlantIdsForTest(String[] ids) {
        plantIdsOverride = ids == null ? null : ids.clone();
    }

    /** 当前启用厂别（产销配置；库空回落 {@link #SALES_FORECAST_PLANT_IDS}）。 */
    public static String[] activeSalesForecastPlantIds() {
        String[] over = plantIdsOverride;
        if (over != null) {
            return over.clone();
        }
        ModelProdSalesPlantConfigSupport s = ModelProdSalesPlantConfigSupport.tryGet();
        if (s != null) {
            return s.activePlantIds();
        }
        return SALES_FORECAST_PLANT_IDS.clone();
    }

    /** 当前模板业务分类行（随厂别配置变化）。 */
    public static String[] activeDateTemplateBizCategories() {
        String[] over = plantIdsOverride;
        if (over != null) {
            return buildDateTemplateBizCategoriesForPlants(over);
        }
        ModelProdSalesPlantConfigSupport s = ModelProdSalesPlantConfigSupport.tryGet();
        if (s != null) {
            return s.dateTemplateBizCategories();
        }
        return DATE_TEMPLATE_BIZ_CATEGORIES.clone();
    }

    /**
     * 扩厂前标准厂别（仅兼容旧「产销数据」套行序；新模板 / 新生成一律用 {@link #SALES_FORECAST_PLANT_IDS}）。
     */
    public static final String[] LEGACY_SALES_FORECAST_PLANT_IDS = {
            "1000", "2000", "5000", "6000"
    };

    /**
     * 分厂、集团汇总套内类别的 10 行。项目表和填写模板的业务分类不写后 9 行。
     */
    public static final String[] PROJECT_SUITE_LABELS = {
            "销售预测",
            "PMC回复出货",
            "投产计划-DP",
            "瓶颈投产-物料",
            "瓶颈投产-产能",
            "投产-光学差异",
            "模块投入",
            "模块-产能",
            "投产-模块差异",
            "模块产出"
    };

    /**
     * 项目表、填写模板每套业务分类。
     * 销售预测、瓶颈物料、良率、周期、各厂比例。不含 PMC 到模块产出。
     * 「Optics/Module 投产厂别 (xxxx)」按厂别各两行：格子里填的是比例，月→周滚动原样复制，禁止 ÷4。
     */
    public static final String[] DATE_TEMPLATE_BIZ_CATEGORIES =
            buildDateTemplateBizCategoriesForPlants(SALES_FORECAST_PLANT_IDS, false);

    /**
     * 与当前模板相同的六厂行序。旧上传行数对得上时仍按这份认。
     */
    public static final String[] PRIOR_DATE_TEMPLATE_BIZ_CATEGORIES =
            buildDateTemplateBizCategoriesForPlants(SALES_FORECAST_PLANT_IDS, false);

    /**
     * 扩厂前套业务分类（14 行：四厂光/模比例，不含项目套后 9 行）。上传校验与套步进须同时认此布局。
     */
    public static final String[] LEGACY_DATE_TEMPLATE_BIZ_CATEGORIES =
            buildDateTemplateBizCategoriesForPlants(LEGACY_SALES_FORECAST_PLANT_IDS, false);

    /** 模板占位文案前缀（套起点识别用） */
    public static final String BIZ_SALES_FORECAST_PREFIX = "销售预测";

    /** 模板默认业务分类：销售预测（需填写厂别） */
    public static final String BIZ_SALES_FORECAST_TEMPLATE =
            DATE_TEMPLATE_BIZ_CATEGORIES[0];

    /** 按厂别列表拼项目表、填写模板的一套业务分类。不含 PMC 到模块产出。 */
    public static String[] buildDateTemplateBizCategoriesForPlants(String[] plantIds) {
        return buildDateTemplateBizCategoriesForPlants(plantIds, false);
    }

    /**
     * @param projectSuiteRows true 只用于认 2026-11-30 那版多出的 9 行，新模板不写
     */
    public static String[] buildDateTemplateBizCategoriesForPlants(String[] plantIds, boolean projectSuiteRows) {
        java.util.ArrayList<String> list = new java.util.ArrayList<String>();
        list.add("销售预测（需填写厂别）");
        if (projectSuiteRows) {
            for (int i = 1; i < PROJECT_SUITE_LABELS.length; i++) {
                list.add(PROJECT_SUITE_LABELS[i]);
            }
        }
        list.add("瓶颈物料");
        list.add("Optics良率");
        list.add("Module 良率");
        list.add("Optics 周期");
        list.add("Module 周期");
        if (plantIds != null) {
            for (String plant : plantIds) {
                list.add(opticsPlantRatioBiz(plant));
            }
            for (String plant : plantIds) {
                list.add(modulePlantRatioBiz(plant));
            }
        }
        return list.toArray(new String[0]);
    }

    /**
     * 上传数据行数推断套模板：优先当前厂别配置套，其次扩厂前四厂；对不上返回 null。
     */
    public static String[] resolveDateTemplateBizCategoriesForDataCount(int dataRowCount) {
        return resolveDateTemplateBizCategoriesForDataCount(dataRowCount, activeSalesForecastPlantIds());
    }

    public static String[] resolveDateTemplateBizCategoriesForDataCount(int dataRowCount, String[] plantIds) {
        if (dataRowCount <= 0) {
            return null;
        }
        String[] ids = plantIds != null && plantIds.length > 0 ? plantIds : SALES_FORECAST_PLANT_IDS;
        String[] curCats = buildDateTemplateBizCategoriesForPlants(ids, false);
        String[] withSuiteRows = buildDateTemplateBizCategoriesForPlants(ids, true);
        int cur = curCats.length;
        int withSuite = withSuiteRows.length;
        int legacy = LEGACY_DATE_TEMPLATE_BIZ_CATEGORIES.length;
        if (dataRowCount % cur == 0) {
            return curCats;
        }
        if (withSuite != cur && dataRowCount % withSuite == 0) {
            return withSuiteRows;
        }
        if (dataRowCount % legacy == 0) {
            return LEGACY_DATE_TEMPLATE_BIZ_CATEGORIES;
        }
        return null;
    }

    /** 光学投产厂别比例业务分类名 */
    public static String opticsPlantRatioBiz(String plantId) {
        return "Optics 投产厂别 (" + String.valueOf(plantId).trim() + ")";
    }

    /** 模块投产厂别比例业务分类名 */
    public static String modulePlantRatioBiz(String plantId) {
        return "Module 投产厂别 (" + String.valueOf(plantId).trim() + ")";
    }

    /** 报错/说明书用：当前配置厂别 1000/2000/… */
    public static String salesForecastPlantIdsJoined() {
        return String.join("/", activeSalesForecastPlantIds());
    }

    /** 说明书用：当前配置厂别 1000 / 2000 / … */
    public static String salesForecastPlantIdsJoinedSpaced() {
        return String.join(" / ", activeSalesForecastPlantIds());
    }

    /**
     * 「产销数据」模板内业务分类相对套起点的行偏移（0=销售预测行）。
     * 扩厂后测试与写格请用此方法，勿写死 start+10 一类下标。
     */
    public static int dateTemplateBizOffset(String bizExact) {
        if (bizExact == null) {
            return -1;
        }
        String[] cats = activeDateTemplateBizCategories();
        for (int i = 0; i < cats.length; i++) {
            if (bizExact.equals(cats[i])) {
                return i;
            }
        }
        return -1;
    }

    /** 业务分类名是否为投产厂别比例行（Optics/Module × 厂别号） */
    public static boolean isPlantRatioBizCategory(String biz) {
        return biz != null && biz.contains("投产厂别");
    }

    /** Module 投产厂别比例行（填写模板动态列浅紫底） */
    public static boolean isModulePlantRatioBizCategory(String biz) {
        if (biz == null) {
            return false;
        }
        String t = biz.trim();
        return t.startsWith("Module") && t.contains("投产厂别");
    }

    /** 是否为销售预测业务行（含「销售预测（需填写厂别）」「销售预测（1000）」等） */
    public static boolean isSalesForecastBizCategory(String biz) {
        if (biz == null) {
            return false;
        }
        String t = biz.trim();
        return t.startsWith(BIZ_SALES_FORECAST_PREFIX);
    }

    /**
     * 从「销售预测（…）」括号内解析唯一厂别。
     * 先整段精确命中（数字或中文名），否则括号内可夹杂其它字符、但只能唯一命中一个配置厂；
     * 短名若是长名的子串（如「深圳」之于「深圳厂」）让位给更长的那个。
     * 对不上当前配置时，仍保留括号内这一段原文当厂别名（旧月份不用改名）。
     * 仍为「需填写厂别」、或明显写了多个厂别时返回 null。
     */
    public static String parseExclusiveSalesForecastPlant(String biz) {
        return parseExclusiveSalesForecastPlant(biz, activeSalesForecastPlantIds());
    }

    public static String parseExclusiveSalesForecastPlant(String biz, String[] plantIds) {
        if (!isSalesForecastBizCategory(biz)) {
            return null;
        }
        String inside = extractBizParenContent(biz.trim());
        if (inside == null) {
            return null;
        }
        String configured = resolveConfiguredPlant(inside, plantIds);
        if (configured != null) {
            return configured;
        }
        return keepUnknownPlantToken(inside);
    }

    /**
     * 厂别文本对不上当前配置时，保留规范化后的原文。
     * 空、「需填写厂别」、公共坑位，或一段里写了多个厂别时返回 null。
     */
    public static String keepUnknownPlantToken(String raw) {
        String norm = normalizePlantToken(raw);
        if (norm.isEmpty() || norm.contains("需填写厂别")) {
            return null;
        }
        if (norm.indexOf('、') >= 0 || norm.indexOf('/') >= 0 || norm.indexOf(',') >= 0
                || norm.indexOf('，') >= 0 || norm.indexOf(';') >= 0 || norm.indexOf('；') >= 0
                || norm.indexOf('+') >= 0 || norm.indexOf('|') >= 0
                || norm.indexOf('&') >= 0 || norm.indexOf('＆') >= 0) {
            return null;
        }
        int he = norm.indexOf('和');
        if (he > 0 && he + 1 < norm.length()
                && Character.isDigit(norm.charAt(he - 1))
                && Character.isDigit(norm.charAt(he + 1))) {
            return null;
        }
        if (isPublicTailSheet(norm) || isPublicSheetSlot(norm)) {
            return null;
        }
        return norm;
    }

    /**
     * 把表内厂别文本对齐到当前配置（数字或中文）。
     * 精确命中优先；否则取唯一的最长包含（「1000-SZ」→ 1000，「深圳厂」不会被「深圳」抢走）。
     */
    public static String resolveConfiguredPlant(String raw, String[] plantIds) {
        String normRaw = normalizePlantToken(raw);
        if (normRaw.isEmpty() || normRaw.contains("需填写厂别")) {
            return null;
        }
        String[] source = plantIds != null && plantIds.length > 0
                ? plantIds
                : SALES_FORECAST_PLANT_IDS;
        String exact = null;
        for (String plant : source) {
            if (plant == null || plant.isEmpty()) {
                continue;
            }
            if (normalizePlantToken(plant).equals(normRaw)) {
                if (exact != null && !exact.equals(plant)) {
                    return null;
                }
                exact = plant;
            }
        }
        if (exact != null) {
            return exact;
        }
        java.util.ArrayList<String> hits = new java.util.ArrayList<String>();
        for (String plant : source) {
            if (plant == null || plant.isEmpty()) {
                continue;
            }
            String n = normalizePlantToken(plant);
            if (!n.isEmpty() && normRaw.contains(n)) {
                hits.add(plant);
            }
        }
        java.util.ArrayList<String> kept = new java.util.ArrayList<String>();
        for (String hit : hits) {
            String hn = normalizePlantToken(hit);
            boolean dominated = false;
            for (String other : hits) {
                if (other == hit) {
                    continue;
                }
                String on = normalizePlantToken(other);
                if (on.length() > hn.length() && on.contains(hn)) {
                    dominated = true;
                    break;
                }
            }
            if (!dominated) {
                kept.add(hit);
            }
        }
        if (kept.size() == 1) {
            return kept.get(0);
        }
        return null;
    }

    /** 厂别比较用：去空白，全角数字/字母转半角。中文原样保留。 */
    public static String normalizePlantToken(String raw) {
        if (raw == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (Character.isWhitespace(ch) || ch == '\u3000') {
                continue;
            }
            if (ch >= '０' && ch <= '９') {
                ch = (char) ('0' + (ch - '０'));
            } else if (ch >= 'Ａ' && ch <= 'Ｚ') {
                ch = (char) ('A' + (ch - 'Ａ'));
            } else if (ch >= 'ａ' && ch <= 'ｚ') {
                ch = (char) ('a' + (ch - 'ａ'));
            }
            sb.append(ch);
        }
        return sb.toString();
    }

    /** 取出业务分类中全角/半角括号内文本；无括号返回 null */
    public static String extractBizParenContent(String biz) {
        if (biz == null) {
            return null;
        }
        int start = -1;
        int end = -1;
        for (int i = 0; i < biz.length(); i++) {
            char ch = biz.charAt(i);
            if (ch == '（' || ch == '(') {
                start = i + 1;
            } else if ((ch == '）' || ch == ')') && start >= 0) {
                end = i;
                break;
            }
        }
        if (start < 0 || end < start) {
            return null;
        }
        return biz.substring(start, end);
    }

    /**
     * 历史中间态业务 Sheet 名「产销数据」。
     * 新模板 / 上传 / 公式版统一用 {@link #PROJECT_SUMMARY_SHEET_NAME}「项目」；
     * 读旧文件时仍认此名，已是「项目」则不再改名。
     */
    public static final String SHEET_PROD_SALES_DATA = "产销数据";

    /** @deprecated 使用 {@link #SHEET_PROD_SALES_DATA} */
    public static final String SHEET_PERSONAL_DATA = SHEET_PROD_SALES_DATA;

    /** @deprecated 使用 {@link #MASTER_DATA_HEADERS} */
    public static final String[] PERSONAL_DATA_HEADERS = MASTER_DATA_HEADERS;

    public static boolean isPublicSheetSlot(String sheetName) {
        return normalizePublicSheetSlot(sheetName) != null;
    }

    public static String normalizePublicSheetSlot(String sheetName) {
        if (sheetName == null || sheetName.isBlank()) {
            return null;
        }
        String target = sheetName.trim();
        for (String slot : PUBLIC_SHEET_SLOTS) {
            if (slot.equalsIgnoreCase(target)) {
                return slot;
            }
        }
        return null;
    }

    /**
     * 公共透传坑位：上传后原样进终表末尾，不参与厂别生成 / 公式联系。
     */
    public static boolean isPublicTailSheet(String sheetName) {
        if (sheetName == null || sheetName.isBlank()) {
            return false;
        }
        return SHEET_PUBLIC_5001.equals(sheetName.trim());
    }

    /**
     * 判断工作簿内 Sheet 名是否对应该坑位：精确匹配优先，其次名中包含坑位名（忽略大小写）。
     * 例：坑位 PCS_DP_DETAIL 可匹配「PCS_DP_DETAIL」「项目_PCS_DP_DETAIL_2026」。
     */
    public static boolean sheetNameMatchesSlot(String sheetName, String slotName) {
        if (sheetName == null || sheetName.isBlank() || slotName == null || slotName.isBlank()) {
            return false;
        }
        String name = sheetName.trim();
        String slot = slotName.trim();
        if (slot.equalsIgnoreCase(name)) {
            return true;
        }
        return name.toUpperCase(Locale.ROOT).contains(slot.toUpperCase(Locale.ROOT));
    }

    /** 在候选 Sheet 名中选坑位：精确 &gt; 包含；同优先级取先出现的。 */
    public static String pickSheetNameForSlot(Iterable<String> sheetNames, String slotName) {
        if (sheetNames == null || slotName == null || slotName.isBlank()) {
            return null;
        }
        String exact = null;
        String contains = null;
        for (String name : sheetNames) {
            if (name == null || name.isBlank() || isGeneratedOutputSheet(name)) {
                continue;
            }
            String trimmed = name.trim();
            if (slotName.trim().equalsIgnoreCase(trimmed)) {
                if (exact == null) {
                    exact = trimmed;
                }
            } else if (sheetNameMatchesSlot(trimmed, slotName) && contains == null) {
                contains = trimmed;
            }
        }
        return exact != null ? exact : contains;
    }

    /** 良率 Sheet：Item 列中标识良率行的取值 */
    public static final String YIELD_ITEM_LABEL = "良率";

    public static final String COL_ITEM = "Item";
    public static final String COL_PLANT_AREA = "厂区";

    /** 良率 Sheet：无对应周列时投产计划-DP 周除数回退列 */
    public static final String COL_AVG = "AVG";

    /** 良率 Sheet：制程列（光学 / Module 等） */
    public static final String COL_PROCESS = "制程";

    public static final String PROCESS_OPTICAL = "光学";
    public static final String PROCESS_MODULE = "Module";

    /** 四键别名（良率 Sheet 表头可能与产销不一致） */
    public static final String ALIAS_MAJOR_MODEL = "大系列";
    public static final String ALIAS_MODEL_DP_MRP = "机种-CP/MRP";

    /** 销售预测可选列：业务分类（PMC 筛选用） */
    public static final String COL_BIZ_CATEGORY = "业务分类";
    public static final String BIZ_CATEGORY_PLAN_REPLY = "计划回复";

    /** 投产厂区可选列 */
    public static final String COL_PROCESS_CYCLE = "制程周期";
    public static final String COL_OPTICAL_YIELD = "光学良率";
    public static final String COL_MODULE_YIELD = "模块良率";

    /** 厂别结果 Sheet 名：纯厂别号，如 1000、5000 */
    public static String plantOutputSheetName(String plantId) {
        return plantId == null ? "" : plantId.trim();
    }

    /** 是否为加总表 Sheet（「汇总」或历史「产销汇总」；不含「集团汇总」） */
    public static boolean isSummarySheetName(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        String trimmed = name.trim();
        return SUMMARY_SHEET_NAME.equals(trimmed) || SUMMARY_SHEET_NAME_LEGACY.equals(trimmed);
    }

    public static boolean isGroupSummarySheetName(String name) {
        return name != null && GROUP_SUMMARY_SHEET_NAME.equals(name.trim());
    }

    /** 工作簿中的加总表名（优先新名「汇总」） */
    public static String findSummarySheetName(org.apache.poi.ss.usermodel.Workbook wb) {
        if (wb == null) {
            return null;
        }
        if (wb.getSheet(SUMMARY_SHEET_NAME) != null) {
            return SUMMARY_SHEET_NAME;
        }
        if (wb.getSheet(SUMMARY_SHEET_NAME_LEGACY) != null) {
            return SUMMARY_SHEET_NAME_LEGACY;
        }
        return null;
    }

    /** 工作簿中的加总表 Sheet；没有则 null */
    public static org.apache.poi.ss.usermodel.Sheet findSummarySheet(org.apache.poi.ss.usermodel.Workbook wb) {
        String name = findSummarySheetName(wb);
        return name == null ? null : wb.getSheet(name);
    }

    /**
     * 厂别结果 Sheet：数字厂号、产销配置中的厂名（可中文）、或历史「产销」+厂名。
     * 不含「项目」「汇总」「产销数据」、不含公共坑位、不含误用的合并名。
     */
    public static boolean isPlantOutputSheetName(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        String trimmed = name.trim();
        if (isSummarySheetName(trimmed)
                || isGroupSummarySheetName(trimmed)
                || isProjectSummarySheetName(trimmed)
                || SHEET_PROD_SALES_DATA.equals(trimmed)
                || isPublicSheetSlot(trimmed)) {
            return false;
        }
        for (String legacy : LEGACY_COMBINED_PLANT_SHEETS) {
            if (legacy.equals(trimmed)) {
                return false;
            }
        }
        // 纯数字厂号（兼容默认种子）
        if (isDigitsOnly(trimmed)) {
            return true;
        }
        // 历史：产销 + 厂别
        String legacySuffix = null;
        if (trimmed.startsWith(OUTPUT_SHEET_PREFIX_LEGACY)
                && trimmed.length() > OUTPUT_SHEET_PREFIX_LEGACY.length()) {
            legacySuffix = trimmed.substring(OUTPUT_SHEET_PREFIX_LEGACY.length()).trim();
            if (isDigitsOnly(legacySuffix)) {
                return true;
            }
        }
        // 产销配置中的厂名（含中文）
        for (String plant : activeSalesForecastPlantIds()) {
            if (plant == null || plant.isEmpty()) {
                continue;
            }
            if (trimmed.equals(plant)) {
                return true;
            }
            if (legacySuffix != null && legacySuffix.equals(plant)) {
                return true;
            }
            if (trimmed.equals(OUTPUT_SHEET_PREFIX_LEGACY + plant)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 当前产销配置里的厂别表。不含「汇总」、不含任意数字页、不含 5001。
     * 旧名「产销」+厂别也算。
     */
    public static boolean isActivePlantSheetName(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        String trimmed = name.trim();
        if (isPublicSheetSlot(trimmed) || isPublicTailSheet(trimmed)) {
            return false;
        }
        String legacySuffix = null;
        if (trimmed.startsWith(OUTPUT_SHEET_PREFIX_LEGACY)
                && trimmed.length() > OUTPUT_SHEET_PREFIX_LEGACY.length()) {
            legacySuffix = trimmed.substring(OUTPUT_SHEET_PREFIX_LEGACY.length()).trim();
        }
        for (String plant : activeSalesForecastPlantIds()) {
            if (plant == null || plant.isEmpty()) {
                continue;
            }
            if (trimmed.equals(plant) || trimmed.equals(OUTPUT_SHEET_PREFIX_LEGACY + plant)) {
                return true;
            }
            if (legacySuffix != null && legacySuffix.equals(plant)) {
                return true;
            }
        }
        return false;
    }

    /** 拆分只处理这几张：项目、集团汇总、当前配置厂别。 */
    public static boolean isSplitScopeSheet(String name) {
        return isProjectSummarySheetName(name)
                || isGroupSummarySheetName(name)
                || isActivePlantSheetName(name);
    }

    public static boolean isDigitsOnly(String s) {
        if (s == null || s.isEmpty()) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isDigit(s.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    public static boolean isSortMapSheet(String name) {
        return name != null && SHEET_SORT_MAP.equals(name.trim());
    }

    /**
     * 集成过程中可清掉的旧结果 Sheet（厂别表 / 加总表）。
     * 个人填报「产销数据」不在此列；最终簿里「项目」= 月集成重命名，在裁剪阶段处理。
     */
    public static boolean isGeneratedOutputSheet(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        String trimmed = name.trim();
        if (SHEET_PROD_SALES_DATA.equals(trimmed) || isProjectSummarySheetName(trimmed)) {
            return false;
        }
        return isSummarySheetName(name) || isPlantOutputSheetName(name);
    }

    public static final String MODE_FORMULA = "formula";
    public static final String MODE_DATA = "data";
    /** 第三步「投产-DP测试A」：整厂 0/1 跨厂 */
    public static final String MODE_FORMULA_DP_TEST = "formula-dp-test";
    /** 第三步「投产-DP测试B」：两段式，剩余 R×光%(W_normal) */
    public static final String MODE_FORMULA_DP_TEST_B = "formula-dp-test-b";
    /** 第三步「投产-DP测试C」：两段式，剩余 R×100% 仅销售预测厂 */
    public static final String MODE_FORMULA_DP_TEST_C = "formula-dp-test-c";
    /** 旧入口，与公式版相同：投产-DP 走落点周写入 */
    public static final String MODE_FORMULA_DP_TEST_WEEK = "formula-dp-test-week";

    public static boolean isFormulaDpTestMode(String mode) {
        if (mode == null) {
            return false;
        }
        String m = mode.trim();
        return MODE_FORMULA_DP_TEST.equalsIgnoreCase(m) || "dp-test".equalsIgnoreCase(m);
    }

    public static boolean isFormulaDpTestBMode(String mode) {
        if (mode == null) {
            return false;
        }
        String m = mode.trim();
        return MODE_FORMULA_DP_TEST_B.equalsIgnoreCase(m) || "dp-test-b".equalsIgnoreCase(m);
    }

    public static boolean isFormulaDpTestCMode(String mode) {
        if (mode == null) {
            return false;
        }
        String m = mode.trim();
        return MODE_FORMULA_DP_TEST_C.equalsIgnoreCase(m) || "dp-test-c".equalsIgnoreCase(m);
    }

    public static boolean isFormulaDpTestWeekMode(String mode) {
        if (mode == null) {
            return false;
        }
        String m = mode.trim();
        return MODE_FORMULA_DP_TEST_WEEK.equalsIgnoreCase(m) || "dp-test-week".equalsIgnoreCase(m);
    }

    /** A/B/C/落点周 任一测试版 */
    public static boolean isAnyFormulaDpTestMode(String mode) {
        return isFormulaDpTestMode(mode) || isFormulaDpTestBMode(mode) || isFormulaDpTestCMode(mode)
                || isFormulaDpTestWeekMode(mode);
    }

    public static boolean isDataMode(String mode) {
        return mode != null && MODE_DATA.equalsIgnoreCase(mode.trim());
    }
}
