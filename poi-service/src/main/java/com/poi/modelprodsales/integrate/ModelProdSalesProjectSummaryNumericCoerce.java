package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesPercentSupport;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;

/**
 * 将「项目汇总」动态列文本数字收成真正数值（"-" / 空 → 空白），
 * 以便下游产销公式可直引、少做防护。百分比行按小数写入。
 */
public final class ModelProdSalesProjectSummaryNumericCoerce {

    private ModelProdSalesProjectSummaryNumericCoerce() {
    }

    public static void apply(Sheet sheet) {
        if (sheet == null) {
            return;
        }
        int headerRow0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        int fixed = ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS.length;
        int bizCol = -1;
        for (int c = 0; c < fixed; c++) {
            if ("业务分类".equals(ModelProdSalesConstants.DATE_TEMPLATE_FIXED_HEADERS[c])) {
                bizCol = c;
                break;
            }
        }
        if (bizCol < 0) {
            bizCol = fixed - 1;
        }

        int lastRow = sheet.getLastRowNum();
        for (int r = headerRow0 + 1; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            String biz = ModelProdSalesCellReader.read(sheet, r, bizCol);
            boolean percent = ModelProdSalesPercentSupport.isPercentBiz(biz);
            short last = row.getLastCellNum();
            for (int c = fixed; c < last; c++) {
                Cell cell = row.getCell(c);
                if (cell == null) {
                    continue;
                }
                coerceCell(cell, percent);
            }
        }
    }

    private static void coerceCell(Cell cell, boolean percent) {
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA || type == CellType.NUMERIC || type == CellType.BLANK) {
            return;
        }
        if (type != CellType.STRING) {
            return;
        }
        String t = cell.getStringCellValue();
        if (t == null || t.trim().isEmpty() || "-".equals(t.trim())) {
            cell.setBlank();
            return;
        }
        if (percent) {
            Double frac = ModelProdSalesPercentSupport.parseToFraction(t);
            if (frac != null) {
                cell.setCellValue(frac);
            }
            return;
        }
        Double num = parseNumber(t);
        if (num != null) {
            cell.setCellValue(num);
        }
    }

    private static Double parseNumber(String text) {
        if (text == null) {
            return null;
        }
        String t = text.trim().replace(",", "").replace("%", "");
        if (t.isEmpty() || "-".equals(t)) {
            return null;
        }
        try {
            return Double.parseDouble(t);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
