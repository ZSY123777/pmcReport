package com.pva.proddemand;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFCell;

/** 避免 POI {@code setBlank()} 破坏模版里的共享公式区。 */
final class PpExcelCellOps {

    private PpExcelCellOps() {
    }

    static void clearContent(Cell cell) {
        if (cell == null) {
            return;
        }
        stripFormula(cell);
        CellStyle style = cell.getCellStyle();
        Row row = cell.getRow();
        int col = cell.getColumnIndex();
        row.removeCell(cell);
        Cell neu = row.createCell(col);
        if (style != null) {
            neu.setCellStyle(style);
        }
        neu.setBlank();
    }

    static void prepareForValueWrite(Cell cell) {
        if (cell == null) {
            return;
        }
        if (cell.getCellType() == CellType.FORMULA) {
            stripFormula(cell);
        }
    }

    private static void stripFormula(Cell cell) {
        if (cell instanceof XSSFCell) {
            ((XSSFCell) cell).setCellFormula((String) null);
        }
    }
}
