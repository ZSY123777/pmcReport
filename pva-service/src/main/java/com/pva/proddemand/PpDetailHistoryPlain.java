package com.pva.proddemand;

import com.pva.excel.CellValues;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/** 导出前：历史周周期格落成纯数，供总结 SUMIFS 直接求和。 */
final class PpDetailHistoryPlain {

    private PpDetailHistoryPlain() {
    }

    static void coerceWeekCells(Sheet sheet, PpSheetLayout layout, int headerRow1, int dataStart1, int dataEnd1) {
        coerceWeekCells(sheet, layout, headerRow1, dataStart1, dataEnd1, null);
    }

    /** @param versionNo 历史边界按版本算：历史周周期格落成纯数 */
    static void coerceWeekCells(Sheet sheet, PpSheetLayout layout, int headerRow1, int dataStart1, int dataEnd1,
                                String versionNo) {
        if (sheet == null || layout == null || dataEnd1 < dataStart1) {
            return;
        }
        Row header = sheet.getRow(headerRow1 - 1);
        if (header == null) {
            return;
        }
        Row dateBand = headerRow1 > 2 ? sheet.getRow(0) : null;
        Map<Integer, LocalDate> colToDate = new HashMap<>();
        int last = Math.max(header.getLastCellNum(), dateBand == null ? 0 : dateBand.getLastCellNum());
        for (int c = Math.max(0, layout.itemCol + 1); c < last; c++) {
            LocalDate d = PpDetailExportFormulas.weekHeaderDate(header, dateBand, c, headerRow1);
            if (d != null) {
                colToDate.put(c + 1, d);
            }
        }
        if (colToDate.isEmpty()) {
            return;
        }
        for (int r = dataStart1; r <= dataEnd1; r++) {
            Row row = sheet.getRow(r - 1);
            if (row == null) {
                continue;
            }
            for (Map.Entry<Integer, LocalDate> e : colToDate.entrySet()) {
                if (!PpAchievementQuery.isHistoricalForVersion(e.getValue(), versionNo)) {
                    continue;
                }
                Cell cell = row.getCell(e.getKey() - 1);
                if (cell == null || cell.getCellType() == CellType.BLANK) {
                    continue;
                }
                if (cell.getCellType() != CellType.FORMULA) {
                    continue;
                }
                BigDecimal q = CellValues.decimalQtyFromFormulaCache(cell);
                cell.setBlank();
                if (q != null) {
                    double n = q.doubleValue();
                    cell.setCellValue(Math.rint(n) == n ? n : q.doubleValue());
                }
            }
        }
    }
}
