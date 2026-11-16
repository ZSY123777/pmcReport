package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import org.apache.poi.ss.usermodel.Sheet;

/**
 * 「产销数据 / 项目」套步进：按下一行「销售预测」定位套长，兼容扩厂前后不同行数。
 */
public final class ModelProdSalesBizSuiteWalkSupport {

    private ModelProdSalesBizSuiteWalkSupport() {
    }

    /**
     * 从套首行（销售预测）起的实际套行数。
     * <p>优先看到下一套销售预测为止；末套则取不超过当前模板长度的剩余行，
     * 并优先对齐扩厂前 14 行 / 当前模板行数。</p>
     */
    public static int suiteLengthAt(Sheet sheet, int suiteStartRow0, int bizCol, int lastRow) {
        if (sheet == null || bizCol < 0 || suiteStartRow0 < 0 || suiteStartRow0 > lastRow) {
            return 0;
        }
        int max = ModelProdSalesConstants.activeDateTemplateBizCategories().length;
        int legacy = ModelProdSalesConstants.LEGACY_DATE_TEMPLATE_BIZ_CATEGORIES.length;
        for (int r = suiteStartRow0 + 1; r <= lastRow && r < suiteStartRow0 + max; r++) {
            String b = ModelProdSalesCellReader.read(sheet, r, bizCol);
            if (ModelProdSalesConstants.isSalesForecastBizCategory(b)) {
                return Math.max(1, r - suiteStartRow0);
            }
        }
        int remaining = lastRow - suiteStartRow0 + 1;
        if (remaining <= 0) {
            return 0;
        }
        if (remaining >= max) {
            return max;
        }
        if (remaining == legacy) {
            return legacy;
        }
        return remaining;
    }
}
