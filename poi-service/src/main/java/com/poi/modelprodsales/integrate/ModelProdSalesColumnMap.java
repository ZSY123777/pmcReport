package com.poi.modelprodsales.integrate;

import java.util.List;

/**
 * 动态列区间：月区 | 空 | 桥接 | 空 | 周区。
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
        this.monthStart = ModelProdSalesLayout.FIXED_COL_COUNT;
        this.monthCount = ModelProdSalesLayout.monthCount(years);
        this.spacerLeft = monthStart + monthCount;
        this.bridgeStart = spacerLeft + ModelProdSalesLayout.BRIDGE_SPACER_COUNT;
        this.spacerRight = bridgeStart + ModelProdSalesLayout.BRIDGE_COL_COUNT;
        this.weekStart = spacerRight + ModelProdSalesLayout.BRIDGE_SPACER_COUNT;
        this.weekCount = ModelProdSalesLayout.weekCount(years);
        this.totalCols = ModelProdSalesLayout.totalColCount(years);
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

    /** 月列：第 3 行表头为 Jan-26 等 */
    public boolean isMonthCol(int col0) {
        return col0 >= monthStart() && col0 <= monthEnd();
    }

    /** 周列：第 3 行表头为 26/1/1 等，第 2 行有 Jan-26 分组 */
    public boolean isWeekCol(int col0) {
        return col0 >= weekStart() && col0 <= weekEnd();
    }

    /** 桥接四列与左右空列（月区与周区之间） */
    public boolean isBridgeOrSpacerCol(int col0) {
        return col0 >= spacerLeft() && col0 <= spacerRight();
    }

    /** 月区 + 桥接（Total / 产出与回复差异 / WIP+投产*良率与产出差异 / 备注）同一折叠组 */
    public boolean isMonthBridgeBlockCol(int col0) {
        return isMonthCol(col0) || isBridgeOrSpacerCol(col0);
    }

    public int monthBridgeBlockStart() {
        return monthStart();
    }

    public int monthBridgeBlockEnd() {
        return spacerRight();
    }
}
