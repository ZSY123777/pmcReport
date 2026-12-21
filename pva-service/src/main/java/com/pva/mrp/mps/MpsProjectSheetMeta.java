package com.pva.mrp.mps;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 机种产销「项目」Sheet 表头/厂别规则（与 poi {@code ModelProdSalesConstants} + {@code ModelProdSalesHeaderNames} 同口径）。
 * <p>MRP 落库在 PVA，解析逻辑在此复刻，避免 poi 依赖。</p>
 */
public final class MpsProjectSheetMeta {

    public static final String SHEET_PROJECT = "项目";
    public static final String SHEET_PROJECT_LEGACY = "项目汇总";
    public static final String SHEET_PROD_SALES_LEGACY = "产销数据";
    public static final int HEADER_ROW_1_BASED = 14;
    public static final String COL_BIZ_CATEGORY = "业务分类";
    public static final String FIELD_SALES_FORECAST_PLANT = "销售预测厂区";

    /** 与 poi {@link #PROJECT_SUITE_LABELS} 行数同量级，套步进上限回退 */
    public static final int TEMPLATE_SUITE_ROW_CAP = 40;

    public static final String[] DEFAULT_PLANT_IDS = {
            "1000", "2000", "5000", "6000", "7000", "8000"
    };

    public static final String[] PROJECT_INFO_HEADERS = {
            "部门", "速率", "量产PC", "项目号", "RD/智禾 PC",
            "SM/MM", "平台", "大机种", "机种-DP/MRP", "客户", "配置",
            "上月未开工单", "WIP(换算成模块产出)",
            "Module 库存", "VIM库存", "未清销售PO", "Total良率", "总生产周期", "PIC版本", "倍数"
    };

    private static final Map<String, String> HEADER_ALIASES = new LinkedHashMap<>();

    static {
        HEADER_ALIASES.put("厂区-DP", "量产PC");
        HEADER_ALIASES.put("厂区DP", "量产PC");
        HEADER_ALIASES.put("未清销售PC", "未清销售PO");
        HEADER_ALIASES.put("PIC 版本", "PIC版本");
        HEADER_ALIASES.put("项目代码", "项目号");
        HEADER_ALIASES.put("机种", "机种-DP/MRP");
        HEADER_ALIASES.put("业务分类", "类别");
    }

    private MpsProjectSheetMeta() {
    }

    /** 计划长表只读名为「项目」的 Sheet，不读产销数据、厂别页或其它表。 */
    public static Sheet locateProjectSheet(Workbook wb) {
        if (wb == null) {
            return null;
        }
        for (int i = 0; i < wb.getNumberOfSheets(); i++) {
            Sheet s = wb.getSheetAt(i);
            if (s != null && SHEET_PROJECT.equals(s.getSheetName())) {
                return s;
            }
        }
        return null;
    }

    public static String canonicalHeader(String header) {
        if (header == null) {
            return null;
        }
        String name = header.trim();
        for (int i = 0; i < 6; i++) {
            String alias = HEADER_ALIASES.get(name);
            if (alias == null || alias.equals(name)) {
                return name;
            }
            name = alias;
        }
        return name;
    }

    public static boolean headerSame(String left, String right) {
        if (left == null || right == null) {
            return false;
        }
        return canonicalHeader(left).equals(canonicalHeader(right));
    }

    public static String fixedFieldValue(Map<String, String> fields, String canonicalHeader) {
        if (fields == null || canonicalHeader == null) {
            return "";
        }
        String want = canonicalHeader(canonicalHeader);
        String direct = fields.get(want);
        if (direct != null && !direct.isEmpty()) {
            return direct;
        }
        String raw = fields.get(canonicalHeader);
        if (raw != null && !raw.isEmpty()) {
            return raw;
        }
        for (Map.Entry<String, String> entry : fields.entrySet()) {
            if (entry.getKey() == null || !headerSame(want, entry.getKey())) {
                continue;
            }
            String value = entry.getValue();
            if (value != null && !value.isEmpty()) {
                return value;
            }
        }
        return direct != null ? direct : "";
    }

    public static Integer findHeaderCol(Map<String, Integer> colByHeader, String canonicalHeader) {
        if (colByHeader == null || canonicalHeader == null) {
            return null;
        }
        String want = canonicalHeader(canonicalHeader);
        Integer direct = colByHeader.get(want);
        if (direct != null) {
            return direct;
        }
        Integer raw = colByHeader.get(canonicalHeader);
        if (raw != null) {
            return raw;
        }
        for (Map.Entry<String, Integer> entry : colByHeader.entrySet()) {
            if (entry.getKey() != null && want.equals(canonicalHeader(entry.getKey()))) {
                return entry.getValue();
            }
        }
        return null;
    }

    public static boolean isSalesForecastBizCategory(String biz) {
        return biz != null && biz.trim().startsWith("销售预测");
    }

    public static String parseExclusiveSalesForecastPlant(String biz) {
        return parseExclusiveSalesForecastPlant(biz, DEFAULT_PLANT_IDS);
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
        return norm;
    }

    public static String resolveConfiguredPlant(String raw, String[] plantIds) {
        String normRaw = normalizePlantToken(raw);
        if (normRaw.isEmpty() || normRaw.contains("需填写厂别")) {
            return null;
        }
        String[] source = plantIds != null && plantIds.length > 0 ? plantIds : DEFAULT_PLANT_IDS;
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
        java.util.ArrayList<String> hits = new java.util.ArrayList<>();
        for (String plant : source) {
            if (plant == null || plant.isEmpty()) {
                continue;
            }
            String n = normalizePlantToken(plant);
            if (!n.isEmpty() && normRaw.contains(n)) {
                hits.add(plant);
            }
        }
        java.util.ArrayList<String> kept = new java.util.ArrayList<>();
        for (String hit : hits) {
            String hn = normalizePlantToken(hit);
            boolean dominated = false;
            for (String other : hits) {
                if (other.equals(hit)) {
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
}