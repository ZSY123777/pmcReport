package com.poi.modelprodsales;

import com.poi.modelprodsales.integrate.ModelProdSalesLayout;
import com.poi.modelprodsales.integrate.ModelProdSalesPlantColBind;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;

/**
 * 静态入口：生成/校验处读取库表头配置；库不可用时回退代码常量。
 */
@Component
public class ModelProdSalesHeaderCatalog {

    private static ModelProdSalesHeaderMetaSupport META;

    /** 生成集团汇总时临时改成 group，写完还原。平时是分厂。 */
    private static final ThreadLocal<String> OUTPUT_SCOPE = new ThreadLocal<String>();

    @Autowired
    private ModelProdSalesHeaderMetaSupport metaSupport;

    @PostConstruct
    void bind() {
        META = metaSupport;
    }

    public static void useOutputScope(String scope) {
        if (scope == null || scope.isEmpty() || "plant".equals(scope)) {
            OUTPUT_SCOPE.remove();
            return;
        }
        OUTPUT_SCOPE.set(scope);
    }

    public static String[] plantFixedHeaders() {
        return headersOf(outputScope());
    }

    /** 集团汇总自己的固定列。还没配置时与分厂相同。 */
    public static String[] groupFixedHeaders() {
        return headersOf("group");
    }

    private static String outputScope() {
        String scope = OUTPUT_SCOPE.get();
        return scope == null || scope.isEmpty() ? "plant" : scope;
    }

    private static String[] headersOf(String scope) {
        String[] stored = storedFixed(scope);
        if (stored != null) {
            return dropHeader(stored, "倍数");
        }
        if ("group".equals(scope)) {
            String[] plant = storedFixed("plant");
            if (plant != null) {
                return dropHeader(plant, "倍数");
            }
        }
        return dropHeader(ModelProdSalesLayout.FIXED_HEADERS, "倍数");
    }

    /**
     * 生成前：用库 plant 固定表头自动绑定列下标（改库列名/顺序无需手改 Layout 常量）。
     * 库不可用时回退 {@link ModelProdSalesLayout#FIXED_HEADERS}。
     */
    public static ModelProdSalesPlantColBind.Bound syncPlantColumnsFromCatalog() {
        return ModelProdSalesLayout.bindPlantColumns(plantFixedHeaders());
    }

    /** @deprecated 已改为 {@link #syncPlantColumnsFromCatalog()} 自动绑定，不再因不一致抛错 */
    public static void assertPlantFixedHeadersMatchLayout() {
        syncPlantColumnsFromCatalog();
    }

    public static int plantFixedCount() {
        return plantFixedHeaders().length;
    }

    /** 厂别表「类别」列下标；改名后仍按对照找到，找不到则回退末列 */
    public static int plantCategoryColIndex() {
        return indexOfCanonical(plantFixedHeaders(), "类别", Math.max(0, plantFixedCount() - 1));
    }

    public static boolean[] plantMergeFlags() {
        String[] stored = storedFixed(outputScope());
        if (stored != null) {
            return dropFlag(stored, mergeOrFallback(outputScope(), stored.length, true), "倍数");
        }
        String[] raw = ModelProdSalesLayout.FIXED_HEADERS;
        return dropFlag(raw, mergeOrFallback("plant", raw.length, true), "倍数");
    }

    public static boolean[] plantHiddenFlags() {
        String[] stored = storedFixed(outputScope());
        if (stored != null) {
            return dropFlag(stored, hiddenOrFallback(outputScope(), stored.length), "倍数");
        }
        String[] raw = ModelProdSalesLayout.FIXED_HEADERS;
        return dropFlag(raw, hiddenOrFallback("plant", raw.length), "倍数");
    }

    /** 厂别表桥接列：Total、备注（可按库配置改名） */
    public static String[] plantBridgeHeaders() {
        String scope = outputScope();
        return new String[] {
                ruleHeaderName(scope, "plant_total", "Total"),
                ruleHeaderName(scope, "plant_remark", "备注")
        };
    }

    private static String ruleHeaderName(String scope, String expandRule, String fallback) {
        if (META == null) {
            return fallback;
        }
        try {
            String name = META.expandRuleHeaderName(scope, expandRule);
            return (name == null || name.isBlank()) ? fallback : name.trim();
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    /**
     * 填写/项目表上的固定列现名。
     * 列位仍按 fill；与产销配置「项目」(master) 同 link_key 的列用项目现名。
     * 调用方写表头、对齐、校验、找列都应走这里，不要直接读 fill 库原名。
     */
    public static String[] fillFixedHeaders() {
        return fillTemplateHeaders();
    }

    /** fill 库里存的原名（未盖项目现名）。仅宏键位等需要稳定 fill 身份时用。 */
    public static String[] fillStoredHeaders() {
        String[] stored = storedFixed("fill");
        if (stored != null) {
            return stored;
        }
        return ensureBefore(
                ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS, "倍数", "类别");
    }

    /**
     * 生成填写模板时写到表头上的名字。
     * 和「项目」同一关联的列用项目里的现名；类别和周仍用填写这一套。
     */
    public static String[] fillTemplateHeaders() {
        if (META != null) {
            try {
                String[] headers = META.fillTemplateHeaders();
                if (headers != null && headers.length > 0) {
                    return headers;
                }
            } catch (RuntimeException e) {
                // 库不可用时仍用填写套自己的表头
            }
        }
        return fillStoredHeaders();
    }

    public static int fillFixedCount() {
        return fillFixedHeaders().length;
    }

    /** 填写模板「业务分类」列下标 */
    public static int fillBizCategoryColIndex() {
        return indexOfCanonical(fillFixedHeaders(), "业务分类", Math.max(0, fillFixedCount() - 1));
    }

    public static boolean[] fillMergeFlags() {
        String[] stored = storedFixed("fill");
        if (stored != null) {
            return mergeOrFallback("fill", stored.length, true);
        }
        return defaultFillMergeFlags(ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS);
    }

    /**
     * 填写模板回退：项目信息列（含总生产周期、PIC版本）合并；仅「业务分类」分行。
     */
    private static boolean[] defaultFillMergeFlags(String[] headers) {
        if (headers == null) {
            return new boolean[0];
        }
        boolean[] out = new boolean[headers.length];
        for (int i = 0; i < headers.length; i++) {
            String h = headers[i] == null ? "" : headers[i].trim();
            out[i] = !h.isEmpty() && !ModelProdSalesHeaderNames.same("业务分类", h);
        }
        return out;
    }

    public static boolean[] fillHiddenFlags() {
        String[] stored = storedFixed("fill");
        if (stored != null) {
            return hiddenOrFallback("fill", stored.length);
        }
        return hiddenOrFallback("fill", ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length);
    }

    public static String[] masterFixedHeaders() {
        String[] stored = storedFixed("master");
        if (stored != null) {
            return stored;
        }
        return ModelProdSalesConstants.MASTER_DATA_HEADERS;
    }

    /** 项目信息在线填写必填列：来自 master 表头配置的现名。 */
    public static String[] suiteRequiredHeaders() {
        if (META == null) {
            return new String[0];
        }
        try {
            String[] headers = META.suiteRequiredHeaders();
            return headers == null ? new String[0] : headers;
        } catch (RuntimeException e) {
            return new String[0];
        }
    }

    public static int masterFixedCount() {
        return masterFixedHeaders().length;
    }

    /** 填写模板历史周是否按配置隐藏（expand_rule=fill_history_weeks） */
    public static boolean fillHistoryHidden() {
        if (META == null) {
            return true;
        }
        try {
            return META.expandRuleHidden("fill", "fill_history_weeks");
        } catch (RuntimeException e) {
            return true;
        }
    }

    public static String[] publicPcsHeaders() {
        return fixedOrFallback("public", ModelProdSalesConstants.PCS_DP_DETAIL_HEADERS);
    }

    private static String[] dropHeader(String[] headers, String name) {
        if (headers == null || name == null) {
            return headers == null ? new String[0] : headers;
        }
        int count = 0;
        for (int i = 0; i < headers.length; i++) {
            if (!ModelProdSalesHeaderNames.same(name, headers[i])) {
                count++;
            }
        }
        if (count == headers.length) {
            return headers;
        }
        String[] out = new String[count];
        int j = 0;
        for (int i = 0; i < headers.length; i++) {
            if (!ModelProdSalesHeaderNames.same(name, headers[i])) {
                out[j++] = headers[i];
            }
        }
        return out;
    }

    private static boolean[] dropFlag(String[] headers, boolean[] flags, String name) {
        if (headers == null) {
            return flags == null ? new boolean[0] : flags;
        }
        int count = 0;
        for (int i = 0; i < headers.length; i++) {
            if (!ModelProdSalesHeaderNames.same(name, headers[i])) {
                count++;
            }
        }
        boolean[] out = new boolean[count];
        int j = 0;
        for (int i = 0; i < headers.length; i++) {
            if (ModelProdSalesHeaderNames.same(name, headers[i])) {
                continue;
            }
            out[j++] = flags != null && i < flags.length && flags[i];
        }
        return out;
    }

    private static String[] ensureBefore(String[] headers, String name, String before) {
        if (headers == null) {
            return new String[]{name};
        }
        for (int i = 0; i < headers.length; i++) {
            if (name.equals(headers[i] == null ? "" : headers[i].trim())) {
                return headers;
            }
        }
        int at = headers.length;
        for (int i = 0; i < headers.length; i++) {
            if (before.equals(headers[i] == null ? "" : headers[i].trim())) {
                at = i;
                break;
            }
        }
        String[] out = new String[headers.length + 1];
        System.arraycopy(headers, 0, out, 0, at);
        out[at] = name;
        System.arraycopy(headers, at, out, at + 1, headers.length - at);
        return out;
    }

    private static boolean[] ensureFlagBefore(String[] headers, boolean[] flags, String name,
                                              String before, boolean inserted) {
        if (headers == null) {
            return new boolean[]{inserted};
        }
        for (int i = 0; i < headers.length; i++) {
            if (name.equals(headers[i] == null ? "" : headers[i].trim())) {
                return flags == null ? new boolean[headers.length] : flags;
            }
        }
        int at = headers.length;
        for (int i = 0; i < headers.length; i++) {
            if (before.equals(headers[i] == null ? "" : headers[i].trim())) {
                at = i;
                break;
            }
        }
        boolean[] out = new boolean[headers.length + 1];
        int src = 0;
        for (int i = 0; i < out.length; i++) {
            if (i == at) {
                out[i] = inserted;
            } else if (flags != null && src < flags.length) {
                out[i] = flags[src++];
            }
        }
        return out;
    }

    private static int indexOfHeader(String[] headers, String name, int fallback) {
        if (headers == null || name == null) {
            return fallback;
        }
        for (int i = 0; i < headers.length; i++) {
            if (name.equals(headers[i])) {
                return i;
            }
        }
        return fallback;
    }

    private static String[] storedFixed(String scope) {
        if (META == null) {
            return null;
        }
        try {
            String[] headers = META.fixedHeaderNames(scope);
            return headers != null && headers.length > 0 ? headers : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static int indexOfCanonical(String[] headers, String name, int fallback) {
        if (headers == null || name == null) {
            return fallback;
        }
        String want = ModelProdSalesHeaderNames.canonical(name);
        for (int i = 0; i < headers.length; i++) {
            if (headers[i] != null && want.equals(ModelProdSalesHeaderNames.canonical(headers[i]))) {
                return i;
            }
        }
        return fallback;
    }

    private static String[] fixedOrFallback(String scope, String[] fallback) {
        if (META == null) {
            return fallback;
        }
        try {
            String[] headers = META.fixedHeaderNames(scope);
            return headers.length > 0 ? headers : fallback;
        } catch (RuntimeException e) {
            return fallback;
        }
    }

    private static boolean[] mergeOrFallback(String scope, int len, boolean defaultMergeExceptLast) {
        if (META == null) {
            return defaultMergeFlags(len, defaultMergeExceptLast);
        }
        try {
            boolean[] flags = META.fixedMergeFlags(scope);
            if (flags.length == len) {
                return flags;
            }
            boolean[] out = defaultMergeFlags(len, defaultMergeExceptLast);
            System.arraycopy(flags, 0, out, 0, Math.min(flags.length, len));
            return out;
        } catch (RuntimeException e) {
            return defaultMergeFlags(len, defaultMergeExceptLast);
        }
    }

    private static boolean[] hiddenOrFallback(String scope, int len) {
        if (META == null) {
            return new boolean[len];
        }
        try {
            boolean[] flags = META.fixedHiddenFlags(scope);
            if (flags.length == len) {
                return flags;
            }
            boolean[] out = new boolean[len];
            System.arraycopy(flags, 0, out, 0, Math.min(flags.length, len));
            return out;
        } catch (RuntimeException e) {
            return new boolean[len];
        }
    }

    /** 兼容旧行为：固定列除最后一列（类别/业务分类）外合并 */
    private static boolean[] defaultMergeFlags(int len, boolean mergeExceptLast) {
        boolean[] flags = new boolean[len];
        if (!mergeExceptLast) {
            return flags;
        }
        for (int i = 0; i < len - 1; i++) {
            flags[i] = true;
        }
        return flags;
    }
}
