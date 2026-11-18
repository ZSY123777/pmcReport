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
     * <p>看到下一套销售预测为止。查找不限制在当前模板行数内，厂别增减后的旧套也能整套读完。
     * 末套去掉尾部空业务分类；剩余行异常长时才收回当前模板长度。</p>
     */
    public static int suiteLengthAt(Sheet sheet, int suiteStartRow0, int bizCol, int lastRow) {
        if (sheet == null || bizCol < 0 || suiteStartRow0 < 0 || suiteStartRow0 > lastRow) {
            return 0;
        }
        int max = ModelProdSalesConstants.activeDateTemplateBizCategories().length;
        int searchCap = Math.max(max, 80);
        for (int r = suiteStartRow0 + 1; r <= lastRow && r < suiteStartRow0 + searchCap; r++) {
            String b = ModelProdSalesCellReader.read(sheet, r, bizCol);
            if (ModelProdSalesConstants.isSalesForecastBizCategory(b)) {
                return Math.max(1, r - suiteStartRow0);
            }
        }
        int end = lastRow;
        while (end > suiteStartRow0) {
            String b = ModelProdSalesCellReader.read(sheet, end, bizCol);
            if (b != null && !b.trim().isEmpty()) {
                break;
            }
            end--;
        }
        int remaining = end - suiteStartRow0 + 1;
        if (remaining <= 0) {
            return 0;
        }
        if (remaining > searchCap) {
            return max;
        }
        return remaining;
    }
}
