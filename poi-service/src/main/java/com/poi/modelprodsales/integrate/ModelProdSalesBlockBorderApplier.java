package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Sheet;

/**
 * 月/周套缘边框已改为写格时用 {@link ModelProdSalesStyles#periodNumeric(boolean, int)}，
 * 本类保留空实现以免旧调用点编译失败（禁止再用 RegionUtil 事后改边）。
 */
public final class ModelProdSalesBlockBorderApplier {

    private ModelProdSalesBlockBorderApplier() {
    }

    public static void applyPeriodOuterEdges(Sheet sheet, int rowStart0, int rowEnd0,
                                             int colStart0, int colEnd0) {
        // no-op
    }

    public static void applyOuterBorder(Sheet sheet, int rowStart0, int rowEnd0,
                                        int colStart0, int colEnd0) {
        // no-op
    }
}
