package com.poi.modelprodsales;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

/**
 * 良率、投产厂别百分比：Excel 百分比格底层是 0.85，显示为 85%。
 * <p>
 * 显示约定（定稿）：底层小数原样保留；显示百分比；最多两位小数，末尾 0 不显示，
 * 且小数点后没有数字时小数点也收起（不用 {@code 0.##%}，避免出现 {@code 85.%}）。
 * 例：0.85→85%，0.851→85.1%，0.8512→85.12%，0.85123→85.12%，1→100%。
 * 按数值选用 {@code 0%} / {@code 0.0%} / {@code 0.00%}。
 * 公式和抓取用 {@link Cell#getNumericCellValue()}，不要用 DataFormatter 的显示文本再 parse。
 * </p>
 */
public final class ModelProdSalesPercentSupport {

    /** 空格/默认：整数百分比。有数格请用 {@link #yieldDisplayFormatFor(double)}。 */
    public static final String YIELD_DISPLAY_FORMAT = "0%";

    private ModelProdSalesPercentSupport() {
    }

    public static boolean isPercentFormat(Cell cell) {
        if (cell == null) {
            return false;
        }
        CellStyle style = cell.getCellStyle();
        if (style == null) {
            return false;
        }
        String fmt = style.getDataFormatString();
        return fmt != null && fmt.contains("%");
    }

    public static boolean isYieldBiz(String biz) {
        return biz != null && biz.contains("良率");
    }

    /**
     * 良率或投产厂别/投产比例行：周/月列统一用百分比格式（含空格）。
     * 认 Optics/光学良率、Module 良率，以及「投产厂别」「投产比例」写法。
     */
    public static boolean isPercentBiz(String biz) {
        if (biz == null) {
            return false;
        }
        return isYieldBiz(biz) || biz.contains("投产厂别") || biz.contains("投产比例");
    }

    /**
     * 按底层小数选显示格式：整百分数 {@code 0%}，一位 {@code 0.0%}，两位 {@code 0.00%}。
     * 避免 {@code 0.##%} 留下 {@code 85.%}。
     */
    public static String yieldDisplayFormatFor(double fraction) {
        if (Double.isNaN(fraction) || Double.isInfinite(fraction)) {
            return YIELD_DISPLAY_FORMAT;
        }
        long hundredths = Math.round(fraction * 10000.0);
        if (hundredths % 100L == 0L) {
            return "0%";
        }
        if (hundredths % 10L == 0L) {
            return "0.0%";
        }
        return "0.00%";
    }

    /**
     * 解析为 Excel 百分比底层小数：80% / 80 → 0.8；0.8 → 0.8。
     */
    public static Double parseToFraction(String raw) {
        if (raw == null) {
            return null;
        }
        String t = raw.trim();
        if (t.isEmpty() || "-".equals(t) || "—".equals(t) || "－".equals(t)) {
            return null;
        }
        boolean hadPercent = t.contains("%");
        t = t.replace(",", "").replace("%", "").trim();
        // 兼容错误显示「80.%」
        if (t.endsWith(".")) {
            t = t.substring(0, t.length() - 1);
        }
        if (t.isEmpty()) {
            return null;
        }
        try {
            double v = Double.parseDouble(t);
            if (hadPercent || v > 1.0 + 1e-9) {
                return v / 100.0;
            }
            return v;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 中转字符串：保留底层小数的全部有效位，不按 2 位截断。
     * Excel 单元格观感请用 {@link #applyYieldIntegerDisplay(Cell)}。
     */
    public static String formatAsPercent(double fraction) {
        return formatAsPercentExact(fraction);
    }

    /**
     * 读写中转用：由底层小数还原成百分数字符串，不限制小数位，避免滚动/汇总再 parse 丢精度。
     * 例：0.80555 → {@code 80.555%}。
     */
    public static String formatAsPercentExact(double fraction) {
        if (Double.isNaN(fraction) || Double.isInfinite(fraction)) {
            return "";
        }
        BigDecimal pct = BigDecimal.valueOf(fraction).multiply(BigDecimal.valueOf(100));
        pct = pct.stripTrailingZeros();
        if (pct.scale() < 0) {
            pct = pct.setScale(0);
        }
        return pct.toPlainString() + "%";
    }

    /**
     * 空单元格/默认样式：{@code 0%}。有数值时请用 {@link #yieldDisplayFormatFor(double)}。
     */
    public static short percentDataFormat(DataFormat formats) {
        return formats.getFormat(YIELD_DISPLAY_FORMAT);
    }

    /**
     * 良率、投产厂别格按数值套百分比显示格式，不改底层数值。空格套 {@code 0%}。
     */
    public static void applyYieldIntegerDisplay(Cell cell) {
        applyYieldIntegerDisplay(cell, null);
    }

    public static void applyYieldIntegerDisplay(Cell cell, Map<String, CellStyle> cache) {
        if (cell == null) {
            return;
        }
        String fmt = YIELD_DISPLAY_FORMAT;
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA) {
            type = cell.getCachedFormulaResultType();
        }
        if (type == CellType.NUMERIC) {
            fmt = yieldDisplayFormatFor(cell.getNumericCellValue());
        }
        Workbook wb = cell.getSheet().getWorkbook();
        CellStyle old = cell.getCellStyle();
        if (old != null && fmt.equals(old.getDataFormatString())) {
            return;
        }
        String key = (old == null ? "_" : String.valueOf(old.getIndex())) + "|" + fmt;
        if (cache != null && cache.containsKey(key)) {
            cell.setCellStyle(cache.get(key));
            return;
        }
        CellStyle neu = wb.createCellStyle();
        if (old != null) {
            neu.cloneStyleFrom(old);
        }
        neu.setDataFormat(wb.createDataFormat().getFormat(fmt));
        if (cache != null) {
            cache.put(key, neu);
        }
        cell.setCellStyle(neu);
    }

    /**
     * 项目汇总上的良率、投产厂别：按格套百分比显示，数值和公式不动。
     * 供生成后的滚动、以及多份确认表叠成最终汇总时使用。
     */
    public static void applyYieldIntegerDisplay(Workbook workbook) {
        if (workbook == null) {
            return;
        }
        Map<String, CellStyle> cache = new HashMap<String, CellStyle>();
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            Sheet sheet = workbook.getSheetAt(i);
            if (sheet == null || !ModelProdSalesConstants.isProjectSummarySheetName(sheet.getSheetName())) {
                continue;
            }
            applyYieldIntegerDisplay(sheet, cache);
        }
    }

    public static void applyYieldIntegerDisplay(Sheet sheet, Map<String, CellStyle> cache) {
        if (sheet == null) {
            return;
        }
        int headerRow0 = ModelProdSalesConstants.DATE_TEMPLATE_HEADER_ROW - 1;
        int fixed = ModelProdSalesHeaderCatalog.fillFixedCount();
        int bizCol = ModelProdSalesHeaderCatalog.fillBizCategoryColIndex();
        int lastRow = sheet.getLastRowNum();
        for (int r = headerRow0 + 1; r <= lastRow; r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            String biz = com.poi.modelprodsales.integrate.ModelProdSalesCellReader.read(sheet, r, bizCol);
            if (!isPercentBiz(biz)) {
                continue;
            }
            short last = row.getLastCellNum();
            for (int c = fixed; c < last; c++) {
                Cell cell = row.getCell(c);
                if (cell == null) {
                    continue;
                }
                applyYieldIntegerDisplay(cell, cache);
            }
        }
    }
}
