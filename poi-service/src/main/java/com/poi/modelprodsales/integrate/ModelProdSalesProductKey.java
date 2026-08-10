package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;

import java.util.Map;

/**
 * 产品唯一键：全部主数据列（厂区-DP…PIC分类）。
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

    /** @deprecated 缺配置/PIC 时键不完整；请优先 {@link #of(Map)} */
    public static String ofParts(String plantDp, String customer, String country, String series,
                                 String model, String version, String projectCode) {
        return ofParts(plantDp, customer, country, series, model, version, projectCode, null, null);
    }

    public static String ofParts(String plantDp, String customer, String country, String series,
                                 String model, String version, String projectCode,
                                 String config, String picCategory) {
        return ModelProdSalesKeyNormalizer.norm(plantDp) + "\u0001"
                + ModelProdSalesKeyNormalizer.norm(customer) + "\u0001"
                + ModelProdSalesKeyNormalizer.norm(country) + "\u0001"
                + ModelProdSalesKeyNormalizer.norm(series) + "\u0001"
                + ModelProdSalesKeyNormalizer.norm(model) + "\u0001"
                + ModelProdSalesKeyNormalizer.norm(version) + "\u0001"
                + ModelProdSalesKeyNormalizer.norm(projectCode) + "\u0001"
                + ModelProdSalesKeyNormalizer.norm(config) + "\u0001"
                + ModelProdSalesKeyNormalizer.norm(picCategory);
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
