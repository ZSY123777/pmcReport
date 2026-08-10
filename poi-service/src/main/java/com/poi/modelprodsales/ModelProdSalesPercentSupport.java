package com.poi.modelprodsales;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.DataFormat;

/**
 * 良率百分比：Excel 百分比格底层是 0.8，显示应为 80%。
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

    /** 显示用：0.8 → 80% */
    public static String formatAsPercent(double fraction) {
        if (Double.isNaN(fraction) || Double.isInfinite(fraction)) {
            return "";
        }
        double pct = fraction * 100.0;
        if (Math.abs(pct - Math.rint(pct)) < 1e-6) {
            return ((long) Math.rint(pct)) + "%";
        }
        String s = String.format(java.util.Locale.ROOT, "%.4f", pct);
        int end = s.length();
        while (end > 0 && s.charAt(end - 1) == '0') {
            end--;
        }
        if (end > 0 && s.charAt(end - 1) == '.') {
            end--;
        }
        return s.substring(0, end) + "%";
    }

    public static short percentDataFormat(DataFormat formats) {
        return formats.getFormat("0%");
    }
}
