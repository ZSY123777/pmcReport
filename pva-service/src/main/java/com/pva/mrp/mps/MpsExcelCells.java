package com.pva.mrp.mps;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellReference;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.openxmlformats.schemas.spreadsheetml.x2006.main.CTCell;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 单元格显示值：公式格求值/读缓存，与 poi {@code ModelProdSalesCellReader} 同思路（数据格保留 0）。
 */
public final class MpsExcelCells {

    private static final Pattern SINGLE_CELL_REF = Pattern.compile(
            "^=?(?:'((?:[^']|'')*)'|([^'!]+))!\\$?([A-Za-z]{1,3})\\$?(\\d+)$");

    private MpsExcelCells() {
    }

    public static void clearCaches() {
        // no-op（导入不创建 FormulaEvaluator）
    }

    /** 打开工作簿后占位；禁止 evaluateAll。 */
    public static void prepareWorkbook(Workbook wb) {
    }

    /**
     * 套内固定列：公式指向「项目/项目汇总」单格时跟随读值，避免无缓存公式格 evaluate 拖慢导入。
     */
    public static String readSuiteField(Sheet sheet, int row0, int col0) {
        if (sheet == null || row0 < 0 || col0 < 0) {
            return "";
        }
        Row row = sheet.getRow(row0);
        Cell cell = row == null ? null : row.getCell(col0);
        if (cell != null && cell.getCellType() == CellType.FORMULA) {
            String formula = cell.getCellFormula();
            String fromProject = followProjectCell(sheet.getWorkbook(), formula);
            if (fromProject != null && !fromProject.isEmpty()) {
                return fromProject;
            }
        }
        return read(sheet, row0, col0);
    }

    public static String readCell(Cell cell, Workbook workbook) {
        if (cell == null) {
            return "";
        }
        return read(cell, workbook);
    }

    public static String read(Sheet sheet, int row0, int col0) {
        if (sheet == null) {
            return "";
        }
        Row row = sheet.getRow(row0);
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(col0);
        if (cell == null) {
            return "";
        }
        return read(cell, sheet.getWorkbook());
    }

    private static String read(Cell cell, Workbook workbook) {
        if (cell == null) {
            return "";
        }
        CellType type = cell.getCellType();
        if (type == CellType.STRING) {
            return normalize(cell.getStringCellValue());
        }
        if (type == CellType.NUMERIC) {
            return formatNumeric(cell.getNumericCellValue());
        }
        if (type == CellType.BOOLEAN) {
            return String.valueOf(cell.getBooleanCellValue());
        }
        if (type == CellType.BLANK || type == CellType.ERROR) {
            return "";
        }
        if (type == CellType.FORMULA) {
            return readFormulaCell(cell, workbook);
        }
        return "";
    }

    private static String readFormulaCell(Cell cell, Workbook workbook) {
        try {
            CellType cached = cell.getCachedFormulaResultType();
            if (cached == CellType.STRING) {
                return normalize(cell.getStringCellValue());
            }
            if (cached == CellType.NUMERIC) {
                if (!hasRememberedNumeric(cell)) {
                    return "";
                }
                return formatNumeric(cell.getNumericCellValue());
            }
            if (cached == CellType.BOOLEAN) {
                return String.valueOf(cell.getBooleanCellValue());
            }
            if (cached == CellType.BLANK || cached == CellType.ERROR) {
                return "";
            }
        } catch (Exception ignored) {
            // 导入路径不求值（与 poi ModelProdSalesCellReader 一致，避免 xlsm 卡数分钟）
        }
        return "";
    }

    private static String followProjectCell(Workbook workbook, String formula) {
        if (workbook == null || formula == null) {
            return null;
        }
        Matcher matcher = SINGLE_CELL_REF.matcher(formula.trim());
        if (!matcher.matches()) {
            return null;
        }
        String name = matcher.group(1) != null ? matcher.group(1).replace("''", "'") : matcher.group(2);
        if (!MpsProjectSheetMeta.SHEET_PROJECT.equals(name)) {
            return null;
        }
        Sheet project = workbook.getSheet(name);
        if (project == null) {
            return null;
        }
        int col = CellReference.convertColStringToIndex(matcher.group(3));
        int row;
        try {
            row = Integer.parseInt(matcher.group(4)) - 1;
        } catch (NumberFormatException ex) {
            return null;
        }
        return read(project, row, col);
    }

    /** xlsx 公式格是否有 Excel 保存的 {@code <v>} 缓存（无则不能把 POI 默认 0 当真）。 */
    private static boolean hasRememberedNumeric(Cell cell) {
        if (!(cell instanceof XSSFCell) || cell.getCellType() != CellType.FORMULA) {
            return true;
        }
        try {
            CTCell ct = ((XSSFCell) cell).getCTCell();
            return ct.isSetV() && ct.getV() != null && !ct.getV().trim().isEmpty();
        } catch (Exception ex) {
            return false;
        }
    }

    private static String formatNumeric(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return "";
        }
        if (value == Math.floor(value)) {
            return String.valueOf((long) value);
        }
        return String.valueOf(value);
    }

    private static String normalize(String text) {
        return text == null ? "" : text.trim();
    }
}