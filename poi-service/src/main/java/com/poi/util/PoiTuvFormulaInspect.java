package com.poi.util;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.util.CellRangeAddress;

import java.io.File;
import java.io.FileInputStream;

/**
 * 用于调试：检查 T13/T14 是否属于数组公式区域。
 */
public class PoiTuvFormulaInspect {

    public static void main(String[] args) throws Exception {
        String filePath = args != null && args.length > 0 ? args[0] : "src/file/瓶颈汇总.xlsx";
        File file = new File(filePath);
        System.out.println("Inspect file: " + file.getAbsolutePath());

        try (FileInputStream fis = new FileInputStream(file)) {
            Workbook wb = WorkbookFactory.create(fis);
            System.out.println("POI parse OK. sheets=" + wb.getNumberOfSheets());
            for (int i = 0; i < wb.getNumberOfSheets(); i++) {
                System.out.println("  sheet[" + i + "]=" + wb.getSheetAt(i).getSheetName());
            }

            Sheet sheet = wb.getSheetAt(0); // 默认第一个
            Cell cellT13 = getCell(sheet, 19, 12); // T 列=19, 行13=>poi row=12
            System.out.println("cell T13 type=" + (cellT13 == null ? "null" : cellT13.getCellType()));
            if (cellT13 != null) {
                System.out.println("cell T13 isPartOfArrayFormulaGroup=" + cellT13.isPartOfArrayFormulaGroup());
                if (cellT13.isPartOfArrayFormulaGroup()) {
                    try {
                        CellRangeAddress range = cellT13.getArrayFormulaRange();
                        System.out.println("cell T13 arrayFormulaRange=" + range);
                    } catch (Exception e) {
                        System.out.println("getArrayFormulaRange failed: " + e);
                        e.printStackTrace(System.out);
                    }
                }
            }

            Cell cellT14 = getCell(sheet, 19, 13); // T14=>poi row=13
            System.out.println("cell T14 isPartOfArrayFormulaGroup=" + (cellT14 != null && cellT14.isPartOfArrayFormulaGroup()));
        }
    }

    private static Cell getCell(Sheet sheet, int col, int row) {
        Row r = sheet.getRow(row);
        if (r == null) return null;
        return r.getCell(col);
    }
}

