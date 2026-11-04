package com.poi.modelprodsales;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;

import java.math.BigDecimal;
import java.util.HashMap;
import java.util.Map;

/**
 * 良率、投产厂别百分比：Excel 百分比格底层是 0.8，显示为 80%。
 * <p>
 * 显示一律 {@code 0%}（看起来是整数）。底层小数有几位就留几位，不截断、不按两位收。
 * 公式和抓取用 {@link Cell#getNumericCellValue()}，不要用 DataFormatter 的显示文本再 parse。
 * </p>
 */
public final class ModelProdSalesPercentSupport {

    /** 良率、投产厂别显示：整数百分比。不改单元格里的小数。 */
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

    /** 良率或投产厂别比例行：周/月列统一用百分比格式（含空格） */
    public static boolean isPercentBiz(String biz) {
        return isYieldBiz(biz) || (biz != null && biz.contains("投产厂别"));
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
     * 空单元格/默认样式：整数百分比 {@code 0%}。
     * 手填 100 显示成 100%。不用 {@code 0.00%}，也不用 {@code 0.##%}（会显示成 80.%）。
     */
    public static short percentDataFormat(DataFormat formats) {
        return formats.getFormat(YIELD_DISPLAY_FORMAT);
    }

    /**
     * 良率、投产厂别格显示成整数百分比（{@code 0%}），不改底层数值。空格也套上，之后手填仍按整数显示。
     */
    public static void applyYieldIntegerDisplay(Cell cell) {
        applyYieldIntegerDisplay(cell, null);
    }

    public static void applyYieldIntegerDisplay(Cell cell, Map<Short, CellStyle> cache) {
        if (cell == null) {
            return;
        }
        Workbook wb = cell.getSheet().getWorkbook();
        CellStyle old = cell.getCellStyle();
        if (old != null && YIELD_DISPLAY_FORMAT.equals(old.getDataFormatString())) {
            return;
        }
        Short key = old == null ? null : Short.valueOf(old.getIndex());
        if (cache != null && cache.containsKey(key)) {
            cell.setCellStyle(cache.get(key));
            return;
        }
        CellStyle neu = wb.createCellStyle();
        if (old != null) {
            neu.cloneStyleFrom(old);
        }
        neu.setDataFormat(wb.createDataFormat().getFormat(YIELD_DISPLAY_FORMAT));
        if (cache != null) {
            cache.put(key, neu);
        }
        cell.setCellStyle(neu);
    }

    /**
     * 项目汇总上的良率、投产厂别：显示改为整数百分比，数值和公式不动。
     * 供生成后的滚动、以及多份确认表叠成最终汇总时使用。
     */
    public static void applyYieldIntegerDisplay(Workbook workbook) {
        if (workbook == null) {
            return;
        }
        Map<Short, CellStyle> cache = new HashMap<Short, CellStyle>();
        for (int i = 0; i < workbook.getNumberOfSheets(); i++) {
            Sheet sheet = workbook.getSheetAt(i);
            if (sheet == null || !ModelProdSalesConstants.isProjectSummarySheetName(sheet.getSheetName())) {
                continue;
            }
            applyYieldIntegerDisplay(sheet, cache);
        }
    }

    public static void applyYieldIntegerDisplay(Sheet sheet, Map<Short, CellStyle> cache) {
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
