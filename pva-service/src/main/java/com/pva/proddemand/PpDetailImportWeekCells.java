package com.pva.proddemand;

import com.pva.excel.CellValues;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;

import java.math.BigDecimal;

/** 投产明细导入：周列读格与导出 {@link PpDetailWeekColumns} 同一套表头/物理列。 */
final class PpDetailImportWeekCells {

    private PpDetailImportWeekCells() {
    }

    /** 周期数量列禁止合并回退，只读本行物理格（与批注同一单元格）。 */
    static Cell physicalCell(Row row, int col1) {
        if (row == null || col1 < 1) {
            return null;
        }
        return row.getCell(col1 - 1);
    }

    static String readNote(Row row, int col1) {
        return PpDetailNotes.dbValue(PpDetailNotes.textOf(physicalCell(row, col1)));
    }

    static BigDecimal readPastWeekQty(Row row, int col1) {
        Cell cell = physicalCell(row, col1);
        if (cell == null || cell.getCellType() == org.apache.poi.ss.usermodel.CellType.BLANK) {
            return null;
        }
        return CellValues.pastWeekImportQty(cell);
    }

    static BigDecimal readFutureWeekQty(Row row, int col1, boolean formula, PpProdDemandImporter importer,
                                        FormulaEvaluator ev) {
        if (formula || importer == null) {
            return null;
        }
        return importer.decimalPublic(row, col1 - 1, ev);
    }

    static int storedPeriodColNo(PpVersionPeriodLayout.Context layout, PpPeriodHeader ph) {
        if (layout == null || ph == null) {
            return ph == null ? -1 : ph.colNo;
        }
        int canon = layout.resolveStoredCol(ph);
        return canon > 0 ? canon : ph.colNo;
    }

    static String periodLabel(PpPeriodHeader ph) {
        if (ph == null) {
            return "";
        }
        if (ph.periodDate != null) {
            return PpPeriodHeader.formatWeekLabel(ph.periodDate);
        }
        return ph.label == null ? "" : ph.label;
    }
}
