package com.poi.modelprodsales;

import java.util.Locale;

/**
 * 机种产销数据表 — 常量
 */
public final class ModelProdSalesConstants {

    private ModelProdSalesConstants() {
    }

    /**
     * 月集成最终名（个人产销数据叠加后的项目级源表）。
     * 厂别 Sheet（如「1000」）公式直链此 Sheet；原名曾误用「产销汇总」。
     */
    public static final String PROJECT_SUMMARY_SHEET_NAME = "项目汇总";

    /**
     * 厂别加总表：同产品套各项 = 各厂别 Sheet（1000/2000…）对应格相加。
     */
    public static final String SUMMARY_SHEET_NAME = "汇总";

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
     * 项目信息列（主数据 / 产品唯一键 / 厂别表 A–R）。
     * 厂别表随后 S「类别」，月份从 T 起，见 {@link com.poi.modelprodsales.integrate.ModelProdSalesLayout#FIXED_HEADERS}。
     */
    public static final String[] PROJECT_INFO_HEADERS = {
            "部门", "速率", "量产PC", "项目号", "RD/智禾 PC",
            "SM/MM", "平台", "大机种", "机种-DP/MRP", "客户", "配置",
            "上月未开工单", "WIP(换算成模块产出)",
            "Module 库存", "VIM库存", "未清销售PC", "Total良率", "PIC版本"
    };

    /**
     * 产品唯一键 = 全部项目信息列（与 {@link #MASTER_DATA_HEADERS} 一致）。
     * 仅作身份标识；主数据汇总 / 产销表叠套均<strong>不按此键去重合并</strong>，同键多套并存。
     */
    public static final String[] PRODUCT_UNIQUE_KEY_HEADERS = PROJECT_INFO_HEADERS;

    /** 表头原样返回（不再做旧列名归一） */
    public static String canonicalFixedHeader(String header) {
        return header;
    }

    /** 取固定列值：仅按规范名精确匹配 */
    public static String fixedFieldValue(java.util.Map<String, String> fields, String canonicalHeader) {
        if (fields == null || canonicalHeader == null) {
            return "";
        }
        String v = fields.get(canonicalHeader);
        return v == null ? "" : v;
    }

    /** 在表头列映射中查找列下标：仅精确匹配 */
    public static Integer findHeaderCol(java.util.Map<String, Integer> colByHeader, String canonicalHeader) {
        if (colByHeader == null || canonicalHeader == null) {
            return null;
        }
        return colByHeader.get(canonicalHeader);
    }

    /** 销售预测源 Sheet（月数据公式引用） */
    public static final String SHEET_SALES_FORECAST = "销售预测";

    /** 良率 + 制程周期源 Sheet（投产计划-DP 周除数） */
    public static final String SHEET_YIELD_CYCLE = "良率+生产周期";

    /** 公共数据区常用源 Sheet（按 Sheet 名覆盖存储） */
    public static final String SHEET_PCS_DP_DETAIL = "PCS_DP_DETAIL";

    /**
     * 公共区固定坑位（顺序 = 坑位号）。
     * 当前仅开放坑位 1：PCS_DP_DETAIL；后续在此数组末尾追加即可。
     */
    public static final String[] PUBLIC_SHEET_SLOTS = {
            SHEET_PCS_DP_DETAIL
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
     * 产销数据模板固定表头（第 14 行）：项目信息 + 「业务分类」
     * （填报表末列；厂别表对应位置为「类别」）。
     */
    public static final String[] DATE_TEMPLATE_FIXED_HEADERS = {
            "部门", "速率", "量产PC", "项目号", "RD/智禾 PC",
            "SM/MM", "平台", "大机种", "机种-DP/MRP", "客户", "配置",
            "上月未开工单", "WIP(换算成模块产出)",
            "Module 库存", "VIM库存", "未清销售PC", "Total良率", "PIC版本",
            "业务分类"
    };

    /** 日期模板中项目信息合并列（不含业务分类） */
    public static final int DATE_TEMPLATE_MERGE_COL_END = PROJECT_INFO_HEADERS.length - 1;

    /**
     * 产销数据模板表头所在 Excel 行号（1-based）。
     * 上方留空 12 行，第 13 行为分组行，第 14 行为表头。
     */
    public static final int DATE_TEMPLATE_HEADER_ROW = 14;

    /**
     * 每套主数据展开的业务分类行。
     * <p>
     * 「Optics/Module 投产厂别 (xxxx)」八行：格子里填的是<strong>比例</strong>（非数量），
     * 月→周滚动须原样复制，禁止 ÷4。
     */
    public static final String[] DATE_TEMPLATE_BIZ_CATEGORIES = {
            "销售预测",
            "瓶颈物料",
            "Optics良率",
            "Module 良率",
            "Optics 周期",
            "Module 周期",
            "Optics 投产厂别 (1000)",
            "Optics 投产厂别 (2000)",
            "Optics 投产厂别 (5000)",
            "Optics 投产厂别 (6000)",
            "Module 投产厂别 (1000)",
            "Module 投产厂别 (2000)",
            "Module 投产厂别 (5000)",
            "Module 投产厂别 (6000)"
    };

    /** 业务分类名是否为投产厂别比例行（Optics/Module × 厂别号） */
    public static boolean isPlantRatioBizCategory(String biz) {
        return biz != null && biz.contains("投产厂别");
    }

    /**
     * 个人数据区 / 产销数据模板的业务 Sheet 名。
     * 上传时只认此 Sheet（文件名随意）；按月版本存在 excel_files.sheet_name = yyyy-MM。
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

    /** 是否为加总表 Sheet（「汇总」或历史「产销汇总」） */
    public static boolean isSummarySheetName(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        String trimmed = name.trim();
        return SUMMARY_SHEET_NAME.equals(trimmed) || SUMMARY_SHEET_NAME_LEGACY.equals(trimmed);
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

    /** 「1000」等厂别结果 Sheet（不含「项目汇总」「汇总」「产销数据」、不含误用的合并名） */
    public static boolean isPlantOutputSheetName(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        String trimmed = name.trim();
        if (isSummarySheetName(trimmed)
                || PROJECT_SUMMARY_SHEET_NAME.equals(trimmed)
                || SHEET_PROD_SALES_DATA.equals(trimmed)) {
            return false;
        }
        for (String legacy : LEGACY_COMBINED_PLANT_SHEETS) {
            if (legacy.equals(trimmed)) {
                return false;
            }
        }
        // 新名：纯厂别号
        if (isDigitsOnly(trimmed)) {
            return true;
        }
        // 历史：产销 + 厂别号，如 产销1000
        if (!trimmed.startsWith(OUTPUT_SHEET_PREFIX_LEGACY)
                || trimmed.length() <= OUTPUT_SHEET_PREFIX_LEGACY.length()) {
            return false;
        }
        String suffix = trimmed.substring(OUTPUT_SHEET_PREFIX_LEGACY.length());
        return isDigitsOnly(suffix);
    }

    private static boolean isDigitsOnly(String s) {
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

    /**
     * 集成过程中可清掉的旧结果 Sheet（厂别表 / 加总表）。
     * 个人填报「产销数据」不在此列；最终簿里「项目汇总」= 月集成重命名，在裁剪阶段处理。
     */
    public static boolean isGeneratedOutputSheet(String name) {
        if (name == null || name.isEmpty()) {
            return false;
        }
        if (SHEET_PROD_SALES_DATA.equals(name.trim())
                || PROJECT_SUMMARY_SHEET_NAME.equals(name.trim())) {
            return false;
        }
        return isSummarySheetName(name) || isPlantOutputSheetName(name);
    }

    public static final String MODE_FORMULA = "formula";
    public static final String MODE_DATA = "data";
}
