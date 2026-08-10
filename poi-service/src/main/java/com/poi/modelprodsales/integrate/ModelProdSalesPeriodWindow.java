package com.poi.modelprodsales.integrate;

import java.time.YearMonth;

/**
 * 个人产销数据 / 产销表共用的近窗·远窗划分（相对表月版本锚点）。
 * <ul>
 *   <li>历史：锚点之前 → 源表为周列（默认折叠）</li>
 *   <li>近窗：锚点起连续 {@link #NEAR_WEEK_MONTHS} 个月 → 源表仅周列</li>
 *   <li>远窗：其后 → 源表仅月列；最终表写周列时月÷4（文本数字亦支持）</li>
 * </ul>
 * 取数时结合源表列存在性与锚点窗口（见 {@link ModelProdSalesBundleWeekFactIndex}）。
 */
public final class ModelProdSalesPeriodWindow {

    /** 与个人日期模板 {@code NEAR_TERM_WEEK_MONTHS} 一致 */
    public static final int NEAR_WEEK_MONTHS = 3;

    private ModelProdSalesPeriodWindow() {
    }

    public static int periodIndex(YearMonth ym) {
        return ym.getYear() * 12 + ym.getMonthValue();
    }

    public static int periodIndex(int year, int month) {
        return year * 12 + month;
    }

    /** 相对锚点的月偏移：负=历史，0..NEAR-1=近窗，≥NEAR=远窗 */
    public static int offsetFromAnchor(YearMonth ym, YearMonth anchor) {
        if (ym == null || anchor == null) {
            return 0;
        }
        return periodIndex(ym) - periodIndex(anchor);
    }

    public static boolean isHistory(YearMonth ym, YearMonth anchor) {
        return offsetFromAnchor(ym, anchor) < 0;
    }

    /** 锚点起连续近窗月：源表出周列 */
    public static boolean isNearWeekWindow(YearMonth ym, YearMonth anchor) {
        int o = offsetFromAnchor(ym, anchor);
        return o >= 0 && o < NEAR_WEEK_MONTHS;
    }

    public static boolean isNearWeekWindow(int year, int month, YearMonth anchor) {
        return isNearWeekWindow(YearMonth.of(year, month), anchor);
    }

    /** 远窗：源表出月列 */
    public static boolean isFarMonthWindow(YearMonth ym, YearMonth anchor) {
        return offsetFromAnchor(ym, anchor) >= NEAR_WEEK_MONTHS;
    }

    public static boolean isFarMonthWindow(int year, int month, YearMonth anchor) {
        return isFarMonthWindow(YearMonth.of(year, month), anchor);
    }
}
