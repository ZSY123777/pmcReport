package com.poi.modelprodsales.integrate;

import java.time.LocalDate;
import java.time.YearMonth;

/**
 * 瓶颈投产-物料：锚点月及接下来两个月优先引周数据，其余月引月数据并均摊到周。
 * 窗口长度与 {@link ModelProdSalesPeriodWindow#NEAR_WEEK_MONTHS} 对齐。
 * 锚点优先取 {@link ModelProdSalesLayout#periodAnchor()}；无锚点时回退当前日期。
 */
public final class ModelProdSalesBottleneckMaterialPeriod {

    /** @deprecated 使用 {@link ModelProdSalesPeriodWindow#NEAR_WEEK_MONTHS} */
    public static final int WEEK_SOURCE_MONTHS = ModelProdSalesPeriodWindow.NEAR_WEEK_MONTHS;

    private static LocalDate anchorDate = LocalDate.now();

    private ModelProdSalesBottleneckMaterialPeriod() {
    }

    static void setAnchorDateForTest(LocalDate date) {
        anchorDate = date != null ? date : LocalDate.now();
    }

    static void resetAnchorDateForTest() {
        anchorDate = LocalDate.now();
    }

    public static int periodIndex(int year, int month) {
        return ModelProdSalesPeriodWindow.periodIndex(year, month);
    }

    public static int anchorPeriodIndex() {
        YearMonth ym = ModelProdSalesLayout.periodAnchor();
        if (ym != null) {
            return ModelProdSalesPeriodWindow.periodIndex(ym);
        }
        LocalDate d = anchorDate;
        return ModelProdSalesPeriodWindow.periodIndex(d.getYear(), d.getMonthValue());
    }

    /** 当月起共 {@link ModelProdSalesPeriodWindow#NEAR_WEEK_MONTHS} 个月：周优先 */
    public static boolean usesWeekSource(int year, int month) {
        YearMonth anchor = ModelProdSalesLayout.periodAnchor();
        if (anchor == null) {
            LocalDate d = anchorDate;
            anchor = YearMonth.of(d.getYear(), d.getMonthValue());
        }
        return ModelProdSalesPeriodWindow.isNearWeekWindow(year, month, anchor);
    }

    /** 列 period 是否处于「锚点月起连续近窗」周数据窗口。 */
    public static String excelWeekSourceCondition(int year, int month) {
        int p = periodIndex(year, month);
        int anchor = anchorPeriodIndex();
        return "OR("
                + p + "=" + anchor + ","
                + p + "=" + (anchor + 1) + ","
                + p + "=" + (anchor + 2)
                + ")";
    }
}
