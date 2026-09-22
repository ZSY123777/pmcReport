package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Sheet;

/** 周/月表头上方天数行：整行同一条 LET 公式，按表头区间累加天数。 */
final class BnWeekDaysRowWriter {

    private BnWeekDaysRowWriter() {
    }

    static void writeFormulas(Sheet sheet, int weekStartCol, int hdrRow, int ltDaysRow,
                              int weekCount, CellStyle style) {
        if (sheet == null || weekCount <= 0) {
            return;
        }
        String formula = BnFormulaBuilder.weekCumDaysUniversalRow(weekStartCol, hdrRow, ltDaysRow);
        for (int w = 1; w <= weekCount; w++) {
            int outCol = weekStartCol + w - 1;
            BnExportCells.formula(sheet, ltDaysRow, outCol, formula, style);
        }
    }
}
