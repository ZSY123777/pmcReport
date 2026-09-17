package com.poi.modelprodsales.integrate;

import com.poi.modelprodsales.ModelProdSalesHeaderCatalog;

import java.util.List;

/**
 * 动态列区间：月区 | Total | 备注 | 周区（可配置左右空列，当前为 0）。
 * 可选 {@link #periodAnchor()}：表月版本，用于折叠锚点之前的历史周/月列。
 */
public final class ModelProdSalesColumnMap {

    private final List<Integer> years;
    private final java.time.YearMonth periodAnchor;
    private final int monthStart;
    private final int monthCount;
    private final int spacerLeft;
    private final int bridgeStart;
    private final int spacerRight;
    private final int weekStart;
    private final int weekCount;
    private final int totalCols;

    public ModelProdSalesColumnMap(List<Integer> years) {
        this(years, ModelProdSalesLayout.periodAnchor());
    }

    public ModelProdSalesColumnMap(List<Integer> years, java.time.YearMonth periodAnchor) {
        this.years = years;
        this.periodAnchor = periodAnchor;
        this.monthStart = ModelProdSalesHeaderCatalog.plantFixedCount();
        this.monthCount = ModelProdSalesLayout.monthCount(years);
        if (ModelProdSalesLayout.BRIDGE_SPACER_COUNT <= 0) {
            this.spacerLeft = -1;
            this.bridgeStart = monthStart + monthCount;
            this.spacerRight = -1;
            this.weekStart = bridgeStart + ModelProdSalesLayout.BRIDGE_COL_COUNT;
        } else {
            this.spacerLeft = monthStart + monthCount;
            this.bridgeStart = spacerLeft + ModelProdSalesLayout.BRIDGE_SPACER_COUNT;
            this.spacerRight = bridgeStart + ModelProdSalesLayout.BRIDGE_COL_COUNT;
            this.weekStart = spacerRight + ModelProdSalesLayout.BRIDGE_SPACER_COUNT;
        }
        this.weekCount = ModelProdSalesLayout.weekCount(years);
        this.totalCols = weekStart + weekCount;
    }

    public List<Integer> getYears() {
        return years;
    }

    /** 表月版本锚点；空表示不按月折叠历史列 */
    public java.time.YearMonth periodAnchor() {
        return periodAnchor;
    }

    /** 月列对应 YearMonth；非月列返回 null */
    public java.time.YearMonth yearMonthOfMonthCol(int col0) {
        if (!isMonthCol(col0)) {
            return null;
        }
        int offset = col0 - monthStart;
        int yearIdx = offset / ModelProdSalesLayout.MONTHS_PER_YEAR;
        int month = offset % ModelProdSalesLayout.MONTHS_PER_YEAR + 1;
        if (yearIdx < 0 || yearIdx >= years.size()) {
            return null;
        }
        return java.time.YearMonth.of(years.get(yearIdx), month);
    }

    /** 周列对应 YearMonth；非周列返回 null */
    public java.time.YearMonth yearMonthOfWeekCol(int col0) {
        if (!isWeekCol(col0)) {
            return null;
        }
        int offset = col0 - weekStart;
        int perYear = ModelProdSalesLayout.MONTHS_PER_YEAR * ModelProdSalesLayout.WEEKS_PER_MONTH;
        int yearIdx = offset / perYear;
        int rem = offset % perYear;
        int month = rem / ModelProdSalesLayout.WEEKS_PER_MONTH + 1;
        if (yearIdx < 0 || yearIdx >= years.size()) {
            return null;
        }
        return java.time.YearMonth.of(years.get(yearIdx), month);
    }

    /** 是否锚点之前的历史列（月或周） */
    public boolean isHistoryBeforeAnchor(int col0) {
        if (periodAnchor == null) {
            return false;
        }
        java.time.YearMonth ym = isMonthCol(col0) ? yearMonthOfMonthCol(col0) : yearMonthOfWeekCol(col0);
        return ym != null && ym.isBefore(periodAnchor);
    }

    public int monthStart() {
        return monthStart;
    }

    public int monthEnd() {
        return monthStart + monthCount - 1;
    }

    public int monthCount() {
        return monthCount;
    }

    public int spacerLeft() {
        return spacerLeft;
    }

    public int bridgeStart() {
        return bridgeStart;
    }

    public int bridgeTotalCol() {
        return bridgeStart;
    }

    public int bridgeEnd() {
        return bridgeStart + ModelProdSalesLayout.BRIDGE_COL_COUNT - 1;
    }

    public int spacerRight() {
        return spacerRight;
    }

    public int weekStart() {
        return weekStart;
    }

    public int weekEnd() {
        return weekStart + weekCount - 1;
    }

    public int weekCount() {
        return weekCount;
    }

    public int totalCols() {
        return totalCols;
    }

    public int monthCol(int yearIndex, int month) {
        return monthStart + yearIndex * ModelProdSalesLayout.MONTHS_PER_YEAR + (month - 1);
    }

    public int weekCol(int yearIndex, int month, int weekIndex) {
        return weekStart
                + yearIndex * ModelProdSalesLayout.MONTHS_PER_YEAR * ModelProdSalesLayout.WEEKS_PER_MONTH
                + (month - 1) * ModelProdSalesLayout.WEEKS_PER_MONTH
                + weekIndex;
    }

    public int weekColEnd(int yearIndex, int month) {
        return weekCol(yearIndex, month, ModelProdSalesLayout.WEEKS_PER_MONTH - 1);
    }

    /** 月列：主表头行为 YYYY-MM */

    public boolean isMonthCol(int col0) {
        return col0 >= monthStart() && col0 <= monthEnd();
    }

    /** 周列：主表头行为 26/1/1 等，上一行有 Jan-26 分组 */
    public boolean isWeekCol(int col0) {
        return col0 >= weekStart() && col0 <= weekEnd();
    }

    /** 桥接列与左右空列（月区与周区之间）；无空列时仅桥接 */
    public boolean isBridgeOrSpacerCol(int col0) {
        if (col0 < 0) {
            return false;
        }
        if (spacerLeft >= 0 && col0 == spacerLeft) {
            return true;
        }
        if (spacerRight >= 0 && col0 == spacerRight) {
            return true;
        }
        return col0 >= bridgeStart() && col0 <= bridgeEnd();
    }

    /** 月区 + Total/备注（及可选空列）同一折叠组 */
    public boolean isMonthBridgeBlockCol(int col0) {
        return isMonthCol(col0) || isBridgeOrSpacerCol(col0);
    }

    public int monthBridgeBlockStart() {
        return monthStart();
    }

    public int monthBridgeBlockEnd() {
        return bridgeEnd();
    }
}
