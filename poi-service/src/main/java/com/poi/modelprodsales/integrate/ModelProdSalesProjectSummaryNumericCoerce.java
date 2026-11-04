package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;

import com.poi.modelprodsales.ModelProdSalesConstants;
import com.poi.modelprodsales.ModelProdSalesPercentSupport;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

/**
 * 将「项目汇总」动态列文本数字收成真正数值（"-" / 空 → 空白），
 * 以便下游产销公式可直引、少做防护。
 * <p>良率 / 投产厂别行：按小数写入，并统一套百分比显示格式（0.9 → 90%）。</p>
 */
public final class ModelProdSalesProjectSummaryNumericCoerce {

    private ModelProdSalesProjectSummaryNumericCoerce() {
    }

    public static void apply(Sheet sheet) {
        if (sheet == null) {
            return;
        }
        int headerRow0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        int fixed = ModelProdSalesHeaderCatalog.fillFixedCount();
        int bizCol = ModelProdSalesHeaderCatalog.fillBizCategoryColIndex();
        Workbook wb = sheet.getWorkbook();
        CellStyle percentStyle = null;

        int lastRow = sheet.getLastRowNum();
        for (int r = headerRow0 + 1; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            String biz = ModelProdSalesCellReader.read(sheet, r, bizCol);
            boolean percent = ModelProdSalesPercentSupport.isPercentBiz(biz);
            short last = row.getLastCellNum();
            if (last < fixed) {
                continue;
            }
            for (int c = fixed; c < last; c++) {
                Cell cell = row.getCell(c);
                if (cell == null) {
                    continue;
                }
                coerceCell(cell, percent);
                if (percent) {
                    if (percentStyle == null) {
                        percentStyle = createPercentStyle(wb);
                    }
                    ensurePercentFormat(cell, percentStyle);
                    // 有值则按数值收窄显示（80% / 80.5% / 80.25%），不改底层小数
                    ModelProdSalesPercentSupport.applyPercentFormatForValue(cell);
                }
            }
        }
    }

    private static void coerceCell(Cell cell, boolean percent) {
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA || type == CellType.BLANK) {
            return;
        }
        if (type == CellType.NUMERIC) {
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
                cell.setCellValue(frac.doubleValue());
            }
            return;
        }
        Double num = parseNumber(t);
        if (num != null) {
            cell.setCellValue(num.doubleValue());
        }
    }

    /** 百分比行动态列统一显示为百分比（保留原对齐/边框等，只改数字格式） */
    private static void ensurePercentFormat(Cell cell, CellStyle sharedPercent) {
        if (cell == null || sharedPercent == null) {
            return;
        }
        if (ModelProdSalesPercentSupport.isPercentFormat(cell)) {
            return;
        }
        CellStyle old = cell.getCellStyle();
        if (old == null) {
            cell.setCellStyle(sharedPercent);
            return;
        }
        Workbook wb = cell.getSheet().getWorkbook();
        CellStyle neu = wb.createCellStyle();
        neu.cloneStyleFrom(old);
        neu.setDataFormat(sharedPercent.getDataFormat());
        cell.setCellStyle(neu);
    }

    private static CellStyle createPercentStyle(Workbook wb) {
        CellStyle st = wb.createCellStyle();
        st.setDataFormat(ModelProdSalesPercentSupport.percentDataFormat(wb.createDataFormat()));
        return st;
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
            return Double.valueOf(Double.parseDouble(t));
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
