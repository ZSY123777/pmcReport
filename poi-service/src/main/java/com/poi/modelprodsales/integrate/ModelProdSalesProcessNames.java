package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;

/**
 * 良率表「制程」列规范化。
 * <p>Optics ≡ 光学；Module ≡ 模块（与旧表「光学 / 模块」同一套逻辑）。</p>
 */
public final class ModelProdSalesProcessNames {

    private ModelProdSalesProcessNames() {
    }

    /** 将表头或单元格文本规范为光学 / Module；无法识别时返回 trim 后原文。 */
    public static String canonical(String raw) {
        String n = ModelProdSalesKeyNormalizer.norm(raw);
        if (n.isEmpty()) {
            return n;
        }
        if (isOpticalText(n)) {
            return ModelProdSalesConstants.PROCESS_OPTICAL;
        }
        if (isModuleText(n)) {
            return ModelProdSalesConstants.PROCESS_MODULE;
        }
        return n;
    }

    public static boolean matches(String actual, String expectedCanonical) {
        if (expectedCanonical == null || expectedCanonical.isEmpty()) {
            return false;
        }
        return canonical(actual).equals(canonical(expectedCanonical));
    }

    public static boolean isModule(String process) {
        return ModelProdSalesConstants.PROCESS_MODULE.equals(canonical(process));
    }

    public static boolean isOptical(String process) {
        return ModelProdSalesConstants.PROCESS_OPTICAL.equals(canonical(process));
    }

    /** Optics / 光学 / optical */
    private static boolean isOpticalText(String n) {
        return ModelProdSalesConstants.PROCESS_OPTICAL.equals(n)
                || "optics".equalsIgnoreCase(n)
                || "optical".equalsIgnoreCase(n);
    }

    /** Module / 模块 / module */
    private static boolean isModuleText(String n) {
        return ModelProdSalesConstants.PROCESS_MODULE.equalsIgnoreCase(n)
                || "模块".equals(n)
                || "module".equalsIgnoreCase(n);
    }
}
