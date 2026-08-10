package com.poi.modelprodsales.integrate;

/**
 * 四键文本规范化（集成读取、去重、公式匹配须一致）。
 */
public final class ModelProdSalesKeyNormalizer {

    private ModelProdSalesKeyNormalizer() {
    }

    public static String norm(String s) {
        if (s == null) {
            return "";
        }
        return s.trim().replace('\u3000', ' ').replaceAll("\\s+", " ");
    }

    public static boolean equals(String left, String right) {
        return norm(left).equals(norm(right));
    }
}
