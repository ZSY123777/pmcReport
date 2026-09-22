package com.pva.bottleneck;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCell;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCellFormula;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.STCellFormulaType;

/**
 * 公式落盘：经 Sheet/Row/Cell 写入（SXSSF 兼容），落盘前由 {@link BnWorkbookFinish} 展开为独立 NORMAL 公式。
 */
final class BnExcelFormula {

    private BnExcelFormula() {
    }

    /** 导出过程中只写流式 Sheet，禁止绕过 SXSSF 直写底层 XSSF（会导致 Excel 修复）。 */
    static void write(Sheet sheet, int row1, int col1, String formula) {
        Cell cell = cell(sheet, row1, col1);
        cell.setCellFormula(normalize(formula));
    }

    static void writeRaw(XSSFCell cell, String stored) {
        stored = BnOoxmlFormulaSanitizer.prepareForStorage(normalize(stored));
        if (stored == null || stored.isEmpty()) {
            stored = "\"\"";
        }
        CTCell ct = cell.getCTCell();
        if (!ct.isSetR() && cell.getAddress() != null) {
            ct.setR(cell.getAddress().formatAsString());
        }
        if (ct.isSetT()) {
            ct.unsetT();
        }
        if (ct.isSetIs()) {
            ct.unsetIs();
        }
        CTCellFormula xf = ct.isSetF() ? ct.getF() : ct.addNewF();
        xf.setStringValue(stored);
        xf.setT(STCellFormulaType.NORMAL);
        if (xf.isSetSi()) {
            xf.unsetSi();
        }
        if (xf.isSetRef()) {
            xf.unsetRef();
        }
    }

    static String normalize(String formula) {
        if (formula == null) {
            return "";
        }
        String f = formula.trim();
        if (f.startsWith("=")) {
            f = f.substring(1);
        }
        return f;
    }

    private static Cell cell(Sheet sheet, int row1, int col1) {
        Row row = sheet.getRow(row1 - 1);
        if (row == null) {
            row = sheet.createRow(row1 - 1);
        }
        Cell cell = row.getCell(col1 - 1);
        if (cell == null) {
            cell = row.createCell(col1 - 1);
        }
        return cell;
    }
}
