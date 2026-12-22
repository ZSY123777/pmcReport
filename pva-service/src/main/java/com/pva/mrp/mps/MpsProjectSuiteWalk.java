package com.pva.mrp.mps;

import org.apache.poi.ss.usermodel.Sheet;

/**
 * 套步进（对齐 poi {@code ModelProdSalesBizSuiteWalkSupport}）。
 */
public final class MpsProjectSuiteWalk {

    private MpsProjectSuiteWalk() {
    }

    public static int suiteLengthAt(Sheet sheet, int suiteStartRow0, int bizCol, int lastRow) {
        if (sheet == null || bizCol < 0 || suiteStartRow0 < 0 || suiteStartRow0 > lastRow) {
            return 0;
        }
        int max = MpsProjectSheetMeta.TEMPLATE_SUITE_ROW_CAP;
        int searchCap = Math.max(max, 80);
        for (int r = suiteStartRow0 + 1; r <= lastRow && r < suiteStartRow0 + searchCap; r++) {
            String b = MpsExcelCells.read(sheet, r, bizCol);
            if (MpsProjectSheetMeta.isSalesForecastBizCategory(b)) {
                return Math.max(1, r - suiteStartRow0);
            }
        }
        int end = lastRow;
        while (end > suiteStartRow0) {
            String b = MpsExcelCells.read(sheet, end, bizCol);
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