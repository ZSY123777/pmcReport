package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;

/** 原始表/汇总表标题行筛选。 */
final class BnExportAutoFilter {

    private BnExportAutoFilter() {
    }

    static void apply(Sheet sheet, int headerRow1, int lastDataRow1, int firstCol1, int lastCol1) {
        if (sheet == null || headerRow1 <= 0 || lastDataRow1 < headerRow1 || firstCol1 <= 0 || lastCol1 < firstCol1) {
            return;
        }
        sheet.setAutoFilter(new CellRangeAddress(
                headerRow1 - 1, lastDataRow1 - 1, firstCol1 - 1, lastCol1 - 1));
    }
}
