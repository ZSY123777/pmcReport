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

    @Autowired
    private ModelProdSalesHeaderMetaSupport metaSupport;

    @PostConstruct
    void bind() {
        META = metaSupport;
    }

    public static String[] plantFixedHeaders() {
        return dropHeader(fixedOrFallback("plant", ModelProdSalesLayout.FIXED_HEADERS), "倍数");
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

    /** 厂别表「类别」列下标；找不到则回退末列 */
    public static int plantCategoryColIndex() {
        return indexOfHeader(plantFixedHeaders(), "类别", plantFixedCount() - 1);
    }

    public static boolean[] plantMergeFlags() {
        String[] raw = fixedOrFallback("plant", ModelProdSalesLayout.FIXED_HEADERS);
        return dropFlag(raw, mergeOrFallback("plant", raw.length, true), "倍数");
    }

    public static boolean[] plantHiddenFlags() {
        String[] raw = fixedOrFallback("plant", ModelProdSalesLayout.FIXED_HEADERS);
        return dropFlag(raw, hiddenOrFallback("plant", raw.length), "倍数");
    }

    /** 厂别表桥接列：Total、备注（可按库配置改名） */
    public static String[] plantBridgeHeaders() {
        return new String[] {
                ruleHeaderName("plant", "plant_total", "Total"),
                ruleHeaderName("plant", "plant_remark", "备注")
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

    public static String[] fillFixedHeaders() {
        return ensureBefore(
                fixedOrFallback("fill", ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS),
                "倍数", "业务分类");
    }

    public static int fillFixedCount() {
        return fillFixedHeaders().length;
    }

    /** 填写模板「业务分类」列下标 */
    public static int fillBizCategoryColIndex() {
        return indexOfHeader(fillFixedHeaders(), "业务分类", fillFixedCount() - 1);
    }

    public static boolean[] fillMergeFlags() {
        String[] raw = fixedOrFallback("fill", ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS);
        boolean[] flags;
        if (META != null) {
            try {
                boolean[] stored = META.fixedMergeFlags("fill");
                if (stored.length == raw.length) {
                    flags = stored;
                } else {
                    flags = defaultFillMergeFlags(raw);
                    System.arraycopy(stored, 0, flags, 0, Math.min(stored.length, flags.length));
                }
            } catch (RuntimeException e) {
                flags = defaultFillMergeFlags(raw);
            }
        } else {
            flags = defaultFillMergeFlags(raw);
        }
        return ensureFlagBefore(raw, flags, "倍数", "业务分类", true);
    }

    /**
     * 填写模板回退：项目信息列（含 PIC版本）合并；仅「业务分类」分行。
     */
    private static boolean[] defaultFillMergeFlags(String[] headers) {
        if (headers == null) {
            return new boolean[0];
        }
        boolean[] out = new boolean[headers.length];
        for (int i = 0; i < headers.length; i++) {
            String h = headers[i] == null ? "" : headers[i].trim();
            out[i] = !h.isEmpty() && !"业务分类".equals(h);
        }
        return out;
    }

    public static boolean[] fillHiddenFlags() {
        String[] raw = fixedOrFallback("fill", ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS);
        return ensureFlagBefore(raw, hiddenOrFallback("fill", raw.length), "倍数", "业务分类", false);
    }

    public static String[] masterFixedHeaders() {
        return fixedOrFallback("master", ModelProdSalesConstants.MASTER_DATA_HEADERS);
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
            if (!name.equals(headers[i] == null ? "" : headers[i].trim())) {
                count++;
            }
        }
        if (count == headers.length) {
            return headers;
        }
        String[] out = new String[count];
        int j = 0;
        for (int i = 0; i < headers.length; i++) {
            if (!name.equals(headers[i] == null ? "" : headers[i].trim())) {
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
            if (!name.equals(headers[i] == null ? "" : headers[i].trim())) {
                count++;
            }
        }
        boolean[] out = new boolean[count];
        int j = 0;
        for (int i = 0; i < headers.length; i++) {
            if (name.equals(headers[i] == null ? "" : headers[i].trim())) {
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
