package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Sheet;

import java.util.Map;

/**
 * 源 Sheet 实际数据区边界（避免 POI 物理末行 / 整列引用导致公式过重）。
 */
public final class ModelProdSalesSheetDataBounds {

    /** 与 {@link ModelProdSalesDatasetBuilder} 扫描一致：连续空行停止 */
    public static final int MAX_CONSECUTIVE_EMPTY_ROWS = 50;

    /** 公式范围末行在真实末行后再留几行余量 */
    public static final int FORMULA_ROW_BUFFER = 5;

    private ModelProdSalesSheetDataBounds() {
    }

    /**
     * 自数据区起向下扫描，返回最后一行「四键至少一个有值」的行（0-based）。
     * 遇连续 {@link #MAX_CONSECUTIVE_EMPTY_ROWS} 行四键全空则提前结束。
     */
    public static int computeLastDataRow0(Sheet sheet, int headerRow0, Map<String, Integer> keyCols) {
        int majorCol = keyCols.get(ModelProdSalesSheetLayout.KEY_MAJOR_MODEL);
        int modelCol = keyCols.get(ModelProdSalesSheetLayout.KEY_MODEL_DP_MRP);
        int customerCol = keyCols.get(ModelProdSalesSheetLayout.KEY_CUSTOMER);
        int configCol = keyCols.get(ModelProdSalesSheetLayout.KEY_CONFIG);

        int dataStart = headerRow0 + 1;
        int poiLast = sheet.getLastRowNum();
        int lastWithKey = dataStart - 1;
        int consecutiveEmpty = 0;

        for (int r = dataStart; r <= poiLast; r++) {
            if (rowHasAnyKey(sheet, r, majorCol, modelCol, customerCol, configCol)) {
                lastWithKey = r;
                consecutiveEmpty = 0;
            } else {
                consecutiveEmpty++;
                if (consecutiveEmpty >= MAX_CONSECUTIVE_EMPTY_ROWS) {
                    break;
                }
            }
        }
        return Math.max(lastWithKey, dataStart - 1);
    }

    private static boolean rowHasAnyKey(Sheet sheet, int row0,
                                      int majorCol, int modelCol, int customerCol, int configCol) {
        return !ModelProdSalesCellReader.read(sheet, row0, majorCol).isEmpty()
                || !ModelProdSalesCellReader.read(sheet, row0, modelCol).isEmpty()
                || !ModelProdSalesCellReader.read(sheet, row0, customerCol).isEmpty()
                || !ModelProdSalesCellReader.read(sheet, row0, configCol).isEmpty();
    }
}
