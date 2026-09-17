package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;

import java.util.Map;

/**
 * 产品唯一键：全部项目信息列（图3）。
 * 同键不合并，只用于标识；叠表时各套并存。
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
