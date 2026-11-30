package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;

import java.util.Collections;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * 分厂「PMC回复出货」：月格去掉公式，留给手填；周格写成 0 并置灰锁定。
 */
public final class ModelProdSalesPmcPlantCells {

    private static final byte[] GRAY = new byte[]{(byte) 0xD9, (byte) 0xD9, (byte) 0xD9};
    private static final Map<Workbook, CellStyle> LOCKED =
            Collections.synchronizedMap(new WeakHashMap<Workbook, CellStyle>());

    private ModelProdSalesPmcPlantCells() {
    }

    public static void writeSpan(Sheet sheet, int row0, int weekFirst, int weekLast, int monthCol,
                                 CellStyle numeric) {
        if (sheet == null || weekFirst < 0 || weekLast < weekFirst) {
            return;
        }
        for (int c = weekFirst; c <= weekLast; c++) {
            lockWeek(cell(sheet, row0, c), numeric);
        }
        if (monthCol >= 0) {
            openMonth(cell(sheet, row0, monthCol), numeric);
        }
    }

    public static void lockWeek(Cell cell, CellStyle numeric) {
        if (cell == null) {
            return;
        }
        cell.setBlank();
        cell.setCellValue(0d);
        cell.setCellStyle(lockedStyle(cell.getSheet().getWorkbook(), numeric));
    }

    public static void openMonth(Cell cell, CellStyle numeric) {
        if (cell == null) {
            return;
        }
        cell.setBlank();
        if (numeric != null) {
            cell.setCellStyle(numeric);
        }
    }

    private static CellStyle lockedStyle(Workbook wb, CellStyle numeric) {
        CellStyle cached = LOCKED.get(wb);
        if (cached != null) {
            return cached;
        }
        XSSFCellStyle st = (XSSFCellStyle) wb.createCellStyle();
        if (numeric != null) {
            st.cloneStyleFrom(numeric);
        }
        st.setLocked(true);
        st.setFillForegroundColor(new XSSFColor(GRAY, null));
        st.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        LOCKED.put(wb, st);
        return st;
    }

    private static Cell cell(Sheet sheet, int row0, int col) {
        Row row = sheet.getRow(row0);
        if (row == null) {
            row = sheet.createRow(row0);
        }
        Cell cell = row.getCell(col);
        if (cell == null) {
            cell = row.createCell(col);
        }
        return cell;
    }
}
