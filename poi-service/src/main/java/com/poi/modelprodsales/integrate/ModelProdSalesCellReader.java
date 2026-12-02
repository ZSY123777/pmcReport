package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellReference;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 统一读取单元格显示文本。
 * <p>
 * 对齐 bottleneck {@code BottleneckExcelUtils.cellString}：按类型快路径读取，仅在必要时复用 FormulaEvaluator。
 */
public final class ModelProdSalesCellReader {

    private static final DataFormatter FORMATTER = new DataFormatter();
    private static final ThreadLocal<Map<Workbook, FormulaEvaluator>> EVALUATORS =
            ThreadLocal.withInitial(IdentityHashMap::new);

    private ModelProdSalesCellReader() {
    }

    /** 集成线程结束时调用，避免 ThreadLocal 跨请求累积 */
    public static void clearCaches() {
        EVALUATORS.remove();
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
        return read(cell, sheet.getWorkbook());
    }

    public static String read(Cell cell, Workbook workbook) {
        if (cell == null) {
            return "";
        }
        CellType type = cell.getCellType();
        if (type == CellType.STRING) {
            return normalize(cell.getStringCellValue());
        }
        if (type == CellType.NUMERIC) {
            // 百分比：用底层数值做精确中转（不跟 0% 的整数显示），滚动/汇总再 parse 不丢小数
            if (com.poi.modelprodsales.ModelProdSalesPercentSupport.isPercentFormat(cell)) {
                return com.poi.modelprodsales.ModelProdSalesPercentSupport.formatAsPercentExact(
                        cell.getNumericCellValue());
            }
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

    /**
     * 读公式的计算结果。已经有缓存就用缓存。
     * 汇总重写后的公式往往没有缓存，POI 会把这种空缓存读成 0，这里改成求值。
     */
    public static String readCalculated(Sheet sheet, int row0, int col0) {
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
        if (cell.getCellType() == CellType.FORMULA
                && !ModelProdSalesExcelFormula.hasRememberedNumeric(cell)) {
            return evaluate(cell, sheet.getWorkbook());
        }
        return read(cell, sheet.getWorkbook());
    }

    public static boolean isBlank(Sheet sheet, int row0, int col0) {
        return read(sheet, row0, col0).isEmpty();
    }

    /**
     * 对套用。格子还没算出缓存时不要读成空或 0，改用公式原文。
     * 分厂和集团汇总都指向同一格「项目」时，原文一致才能配上同一套。
     */
    private static final Pattern SINGLE_CELL_REF = Pattern.compile(
            "^=?(?:'((?:[^']|'')*)'|([^'!]+))!\\$?([A-Za-z]{1,3})\\$?(\\d+)$");

    /**
     * 认套用。公式如果是指向「项目」的单格，直接读项目表上的字，不依赖缓存，也不把求值失败当成空。
     */
    public static String readSuiteField(Sheet sheet, int row0, int col0) {
        if (sheet == null || row0 < 0 || col0 < 0) {
            return "";
        }
        Row row = sheet.getRow(row0);
        Cell cell = row == null ? null : row.getCell(col0);
        if (cell != null && cell.getCellType() == CellType.FORMULA) {
            String formula = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(cell);
            String fromProject = followProjectCell(sheet.getWorkbook(), formula);
            if (fromProject != null && !fromProject.isEmpty()) {
                return fromProject;
            }
        }
        String calculated = readCalculated(sheet, row0, col0);
        return calculated == null ? "" : calculated;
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
        if (!com.poi.modelprodsales.ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME.equals(name)
                && !com.poi.modelprodsales.ModelProdSalesConstants.PROJECT_SUMMARY_SHEET_NAME_LEGACY.equals(name)) {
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

    public static String readLink(Sheet sheet, int row0, int col0) {
        String shown = read(sheet, row0, col0);
        if (shown != null && !shown.isEmpty()) {
            return shown;
        }
        if (sheet == null) {
            return "";
        }
        Row row = sheet.getRow(row0);
        if (row == null) {
            return "";
        }
        Cell cell = row.getCell(col0);
        if (cell == null || cell.getCellType() != CellType.FORMULA) {
            return shown == null ? "" : shown;
        }
        String formula = ModelProdSalesExcelFormula.getCellFormulaPreservingNewlines(cell);
        return formula == null ? "" : formula.trim();
    }

    private static String readFormulaCell(Cell cell, Workbook workbook) {
        try {
            CellType cached = cell.getCachedFormulaResultType();
            if (cached == CellType.STRING) {
                return normalize(cell.getStringCellValue());
            }
            if (cached == CellType.NUMERIC) {
                // 没写入缓存时，POI 仍把公式当成数字 0。这不是计算结果。
                if (!ModelProdSalesExcelFormula.hasRememberedNumeric(cell)) {
                    return "";
                }
                if (com.poi.modelprodsales.ModelProdSalesPercentSupport.isPercentFormat(cell)) {
                    return com.poi.modelprodsales.ModelProdSalesPercentSupport.formatAsPercentExact(
                            cell.getNumericCellValue());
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
            // 缓存类型读不出来时再求值
        }
        return evaluate(cell, workbook);
    }

    private static String evaluate(Cell cell, Workbook workbook) {
        if (cell == null || workbook == null) {
            return "";
        }
        try {
            FormulaEvaluator evaluator = EVALUATORS.get().computeIfAbsent(
                    workbook, wb -> wb.getCreationHelper().createFormulaEvaluator());
            String text = FORMATTER.formatCellValue(cell, evaluator);
            return text == null ? "" : text.trim();
        } catch (RuntimeException ex) {
            return "";
        }
    }

    private static String formatNumeric(double value) {
        if (value == Math.floor(value) && !Double.isInfinite(value)) {
            return String.valueOf((long) value);
        }
        return String.valueOf(value);
    }

    private static String normalize(String text) {
        return text == null ? "" : text.trim();
    }
}
