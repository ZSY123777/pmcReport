package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;

import java.util.Map;

/**
 * 产品唯一键：全部项目信息列（图3）。
 * 同键不合并，只用于标识；填写项目信息与叠表时各套并存。
 */
public final class ModelProdSalesProductKey {

    private ModelProdSalesProductKey() {
    }

    public static String of(Map<String, String> fixedFields) {
        StringBuilder sb = new StringBuilder();
        for (String h : ModelProdSalesConstants.PRODUCT_UNIQUE_KEY_HEADERS) {
            if (sb.length() > 0) {
                sb.append('\u0001');
            }
            String v = ModelProdSalesConstants.fixedFieldValue(fixedFields, h);
            sb.append(ModelProdSalesKeyNormalizer.norm(v));
        }
        return sb.toString();
    }

    /** @deprecated 缺列时键不完整；请优先 {@link #of(Map)} */
    public static String ofParts(String plantDp, String customer, String country, String series,
                                 String model, String version, String projectCode) {
        return ofParts(plantDp, customer, country, series, model, version, projectCode, null, null);
    }

    /** @deprecated 请优先 {@link #of(Map)}；参数按旧列顺序映射到新键 */
    public static String ofParts(String plantDp, String customer, String country, String series,
                                 String model, String version, String projectCode,
                                 String config, String picCategory) {
        Map<String, String> m = new java.util.LinkedHashMap<String, String>();
        m.put("量产PC", plantDp);
        m.put("客户", customer);
        m.put("机种-DP/MRP", model);
        m.put("项目号", projectCode);
        m.put("配置", config);
        m.put("PIC版本", picCategory);
        // 旧国别/系列/版本不再计入唯一键
        return of(m);
    }

    /**
     * 认套只用到「配置」列（当前表头 A～K）。
     * Total良率以及配置后面的库存、未开工单、总生产周期、PIC版本不参与。
     */
    public static boolean countsInSuiteMatch(String[] headersInOrder, String header) {
        if (header == null || headersInOrder == null) {
            return false;
        }
        String h = ModelProdSalesConstants.canonicalFixedHeader(header.trim());
        if (h == null || h.isEmpty() || "类别".equals(h) || "业务分类".equals(h)
                || "Total良率".equals(h) || "倍数".equals(h)) {
            return false;
        }
        int configAt = -1;
        int at = -1;
        for (int i = 0; i < headersInOrder.length; i++) {
            if (headersInOrder[i] == null) {
                continue;
            }
            String name = ModelProdSalesConstants.canonicalFixedHeader(headersInOrder[i].trim());
            if ("配置".equals(name)) {
                configAt = i;
            }
            if (h.equals(name)) {
                at = i;
            }
        }
        return configAt >= 0 && at >= 0 && at <= configAt;
    }

    public static boolean isBlank(String productKey) {
        if (productKey == null || productKey.isEmpty()) {
            return true;
        }
        for (int i = 0; i < productKey.length(); i++) {
            if (productKey.charAt(i) != '\u0001') {
                return false;
            }
        }
        return true;
    }
}
