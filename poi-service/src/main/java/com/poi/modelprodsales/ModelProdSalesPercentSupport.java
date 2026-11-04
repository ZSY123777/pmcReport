package com.poi.modelprodsales;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormat;
import org.apache.poi.ss.usermodel.Workbook;

/**
 * 良率百分比：Excel 百分比格底层是 0.8，显示应为 80%。
 * <p>
 * 显示格式与取值分离：格式只影响观感；抓取/计算必须用 {@link Cell#getNumericCellValue()}，
 * 不要用 DataFormatter 的显示文本再 parse（会因 {@code 0%} 显示取整而丢小数）。
 * </p>
 */
public final class ModelProdSalesPercentSupport {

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
     * 展示用（最多两位）：0.8 → 80%；0.805 → 80.5%。
     * Excel 单元格显示请用 {@link #applyPercentFormatForValue(Cell)}，不要靠这个截断源值。
     */
    public static String formatAsPercent(double fraction) {
        if (Double.isNaN(fraction) || Double.isInfinite(fraction)) {
            return "";
        }
        double pct = fraction * 100.0;
        pct = Math.rint(pct * 100.0) / 100.0;
        return formatPercentNumber(pct);
    }

    /**
     * 读写中转用：由底层小数还原成百分数字符串，<b>不强制两位</b>，避免滚动/汇总再 parse 丢精度。
     * 例：0.80555 → {@code 80.555%}。
     */
    public static String formatAsPercentExact(double fraction) {
        if (Double.isNaN(fraction) || Double.isInfinite(fraction)) {
            return "";
        }
        double pct = fraction * 100.0;
        if (Math.abs(pct - Math.rint(pct)) < 1e-12) {
            return ((long) Math.rint(pct)) + "%";
        }
        // 足够小数位再去尾零，保证 parseToFraction 能还原
        String s = String.format(java.util.Locale.ROOT, "%.12f", pct);
        return formatPercentNumber(Double.parseDouble(s));
    }

    private static String formatPercentNumber(double pct) {
        if (Math.abs(pct - Math.rint(pct)) < 1e-12) {
            return ((long) Math.rint(pct)) + "%";
        }
        String s = String.format(java.util.Locale.ROOT, "%.12f", pct);
        int end = s.length();
        while (end > 0 && s.charAt(end - 1) == '0') {
            end--;
        }
        if (end > 0 && s.charAt(end - 1) == '.') {
            end--;
        }
        return s.substring(0, end) + "%";
    }

    /**
     * 空单元格/默认样式用的百分比格式。
     * <p>不用 {@code 0.##%}：Excel 会把整数显示成 {@code 80.%}。</p>
     * 有具体数值时应再调 {@link #applyPercentFormatForValue(Cell)}。
     */
    public static short percentDataFormat(DataFormat formats) {
        return formats.getFormat("0.00%");
    }

    /** 按底层小数值选择格式码：整数→0%；一位→0.0%；两位→0.00%。避免「80.%」。 */
    public static String percentFormatCodeForFraction(double fraction) {
        if (Double.isNaN(fraction) || Double.isInfinite(fraction)) {
            return "0.00%";
        }
        double pct = Math.rint(fraction * 10000.0) / 100.0;
        if (Math.abs(pct - Math.rint(pct)) < 1e-9) {
            return "0%";
        }
        if (Math.abs(pct * 10.0 - Math.rint(pct * 10.0)) < 1e-9) {
            return "0.0%";
        }
        return "0.00%";
    }

    /**
     * 按单元格已有数值收窄百分比显示格式（不改数值本身）。
     * 非数值格保持原样。
     */
    public static void applyPercentFormatForValue(Cell cell) {
        if (cell == null) {
            return;
        }
        CellType type = cell.getCellType();
        if (type == CellType.FORMULA) {
            type = cell.getCachedFormulaResultType();
        }
        if (type != CellType.NUMERIC) {
            return;
        }
        double v = cell.getNumericCellValue();
        if (Double.isNaN(v) || Double.isInfinite(v)) {
            return;
        }
        Workbook wb = cell.getSheet().getWorkbook();
        CellStyle old = cell.getCellStyle();
        CellStyle neu = wb.createCellStyle();
        if (old != null) {
            neu.cloneStyleFrom(old);
        }
        neu.setDataFormat(wb.createDataFormat().getFormat(percentFormatCodeForFraction(v)));
        cell.setCellStyle(neu);
    }
}
