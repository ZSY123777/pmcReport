package com.pva.bottleneck;



import org.apache.poi.ss.usermodel.Cell;

import org.apache.poi.ss.usermodel.CellStyle;

import org.apache.poi.ss.usermodel.Row;

import org.apache.poi.ss.usermodel.Sheet;



import java.math.BigDecimal;

import java.time.ZoneId;

import java.util.Date;



final class BnExportCells {

    /** Excel 单元格公式字符上限；超出会被 Excel 视为损坏并删除公式。 */
    static final int EXCEL_FORMULA_MAX_LEN = 8192;

    private BnExportCells() {
    }



    static void header(Sheet sheet, int row1, int col1, String text, CellStyle style) {

        Cell cell = cell(sheet, row1, col1);

        cell.setCellValue(text == null ? "" : text);

        cell.setCellStyle(style);

    }



    static void headers(Sheet sheet, int row1, int startCol1, String[] labels, CellStyle style) {

        for (int i = 0; i < labels.length; i++) {

            header(sheet, row1, startCol1 + i, labels[i], style);

        }

    }



    static void periodHeader(Sheet sheet, int row1, int col1, String dbLabel, BnExportStyles styles,

                             CellStyle textStyle, CellStyle monthStyle) {

        Cell cell = cell(sheet, row1, col1);

        String label = BnPeriodUtil.normalizeStoredLabel(dbLabel);

        if (BnExportSession.isSplitWeekLabel(label)) {
            cell.setCellValue(BnPeriodUtil.exportRangeLabel(label));
            CellStyle split = BnSplitWeekStyle.getOrCreate(sheet.getWorkbook());
            cell.setCellStyle(split != null ? split : textStyle);
            return;
        }

        java.time.LocalDate month = BnPeriodUtil.parseStoredMonthLabel(label);

        if (month != null) {

            Date date = Date.from(month.atStartOfDay(ZoneId.systemDefault()).toInstant());

            cell.setCellValue(date);

            cell.setCellStyle(monthStyle);

            return;

        }

        cell.setCellValue(BnPeriodUtil.exportRangeLabel(label));

        cell.setCellStyle(textStyle);

    }



    /**
     * 公式格：只写样式+占位，公式字符串登记后由 {@link BnZipXlsxFinisher} 直写 OOXML。
     */
    static void formula(Sheet sheet, int row1, int col1, String formula, CellStyle style) {
        formula(sheet, row1, col1, formula, style, false);
    }

    static void formula(Sheet sheet, int row1, int col1, String formula, CellStyle style, boolean arrayFormula) {
        Cell cell = cell(sheet, row1, col1);
        // 仅占位样式；公式由 zip 注入 <f>（不写 <v>，避免 Excel 修复删公式）
        cell.setBlank();
        cell.setCellStyle(style);
        if (formula == null || formula.isEmpty()) {
            // 解析不到列号等场景：留空格，不登记公式
            return;
        }
        if (formula.length() > EXCEL_FORMULA_MAX_LEN) {
            org.slf4j.LoggerFactory.getLogger(BnExportCells.class).warn(
                    "bn formula too long ({} chars) at {}!{}{} — Excel caps cell formulas at {} and will drop it",
                    formula.length(), sheet.getSheetName(), BnExcelRef.colLetter(col1), row1,
                    EXCEL_FORMULA_MAX_LEN);
        }
        BnFormulaRegistry registry = BnExportSession.registry();
        if (registry != null) {
            registry.add(sheet, row1, col1, formula, arrayFormula);
        } else {
            BnExcelFormula.writeStored(sheet, row1, col1, BnExcelFormula.forStorage(formula));
        }
    }

    /** 投产计划：先留下导入时的缓存值，再登记公式，导出后公式栏和格子值都在。 */
    static void formulaKeepValue(Sheet sheet, int row1, int col1, String formula, CellStyle style) {
        if (formula == null || formula.isEmpty()) {
            return;
        }
        Cell cell = cell(sheet, row1, col1);
        if (style != null) {
            cell.setCellStyle(style);
        }
        if (formula.length() > EXCEL_FORMULA_MAX_LEN) {
            org.slf4j.LoggerFactory.getLogger(BnExportCells.class).warn(
                    "bn formula too long ({} chars) at {}!{}{} — Excel caps cell formulas at {} and will drop it",
                    formula.length(), sheet.getSheetName(), BnExcelRef.colLetter(col1), row1,
                    EXCEL_FORMULA_MAX_LEN);
        }
        BnFormulaRegistry registry = BnExportSession.registry();
        if (registry != null) {
            registry.add(sheet, row1, col1, formula, false);
        } else {
            BnExcelFormula.writeStored(sheet, row1, col1, BnExcelFormula.forStorage(formula));
        }
    }



    static void autoSizePeriodColumn(Sheet sheet, int col1, String dbLabel) {

        String label = BnPeriodUtil.exportRangeLabel(BnPeriodUtil.normalizeStoredLabel(dbLabel));

        if (label.isEmpty()) {

            return;

        }

        int width = Math.max((label.length() + 1) * 256, 9 * 256);

        sheet.setColumnWidth(col1 - 1, Math.min(width, 255 * 256));

    }



    /** 数量格：null 按 0 写出，避免空白导致 SUMPRODUCT 失效。 */
    static void qty(Sheet sheet, int row1, int col1, BigDecimal value, CellStyle qtyStyle) {
        Cell cell = cell(sheet, row1, col1);
        cell.setCellValue(value == null ? 0d : value.doubleValue());
        cell.setCellStyle(qtyStyle);
    }

    static void value(Sheet sheet, int row1, int col1, Object value, CellStyle textStyle, CellStyle qtyStyle) {
        Cell cell = cell(sheet, row1, col1);
        if (value == null || (value instanceof String && ((String) value).isEmpty())) {
            cell.setBlank();
            cell.setCellStyle(textStyle);
            return;
        }
        if (value instanceof BigDecimal) {
            cell.setCellValue(((BigDecimal) value).doubleValue());
            cell.setCellStyle(qtyStyle);
            return;
        }
        if (value instanceof Number) {
            cell.setCellValue(((Number) value).doubleValue());
            cell.setCellStyle(qtyStyle);
            return;
        }
        cell.setCellValue(String.valueOf(value));
        cell.setCellStyle(textStyle);
    }

    /** 强制按 Excel 文本格式（@）写出，用于工厂/评估范围/报废率等纯文本列。 */
    static void textValue(Sheet sheet, int row1, int col1, Object value, CellStyle textAtStyle) {
        Cell cell = cell(sheet, row1, col1);
        String text = asExportText(value);
        if (text.isEmpty()) {
            cell.setBlank();
        } else {
            cell.setCellValue(text);
        }
        cell.setCellStyle(textAtStyle);
    }

    static void textValue(Sheet sheet, int row1, int col1, Object value, BnExportStyles styles, CellStyle baseStyle) {
        textValue(sheet, row1, col1, value, styles.textAtFor(baseStyle));
    }

    static String asExportText(Object value) {
        if (value == null) {
            return "";
        }
        if (value instanceof BigDecimal) {
            return ((BigDecimal) value).stripTrailingZeros().toPlainString();
        }
        if (value instanceof Double || value instanceof Float) {
            return BigDecimal.valueOf(((Number) value).doubleValue()).stripTrailingZeros().toPlainString();
        }
        if (value instanceof Number) {
            return String.valueOf(value);
        }
        return String.valueOf(value).trim();
    }



    static void values(Sheet sheet, int row1, int startCol1, Object[] values, CellStyle textStyle, CellStyle qtyStyle) {

        for (int i = 0; i < values.length; i++) {

            value(sheet, row1, startCol1 + i, values[i], textStyle, qtyStyle);

        }

    }



    static Cell cellAt(Sheet sheet, int row1, int col1) {
        return cell(sheet, row1, col1);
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


