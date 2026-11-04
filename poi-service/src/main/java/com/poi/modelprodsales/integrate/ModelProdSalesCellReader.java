package com.poi.modelprodsales.integrate;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.FormulaEvaluator;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.util.IdentityHashMap;
import java.util.Map;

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
            // 百分比：用底层数值做精确中转（不跟显示格式、不强制两位），滚动/汇总再 parse 不丢精度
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

    public static boolean isBlank(Sheet sheet, int row0, int col0) {
        return read(sheet, row0, col0).isEmpty();
    }

    private static String readFormulaCell(Cell cell, Workbook workbook) {
        try {
            CellType cached = cell.getCachedFormulaResultType();
            if (cached == CellType.STRING) {
                return normalize(cell.getStringCellValue());
            }
            if (cached == CellType.NUMERIC) {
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
            // fall through to evaluator
        }
        if (workbook == null) {
            return "";
        }
        FormulaEvaluator evaluator = EVALUATORS.get().computeIfAbsent(
                workbook, wb -> wb.getCreationHelper().createFormulaEvaluator());
        String text = FORMATTER.formatCellValue(cell, evaluator);
        return text == null ? "" : text.trim();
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
