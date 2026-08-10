package com.poi.modelprodsales.integrate;

import java.util.Arrays;
import java.util.List;

/**
 * 输出 Sheet 周列有序索引，用于制程周期偏移。
 */
public final class ModelProdSalesWeekAxis {

    private final int[] weekCols;
    private final String[] weekLabels;

    private ModelProdSalesWeekAxis(int[] weekCols, String[] weekLabels) {
        this.weekCols = weekCols;
        this.weekLabels = weekLabels;
    }

    public static ModelProdSalesWeekAxis of(ModelProdSalesColumnMap cols) {
        int n = cols.weekCount();
        int[] arr = new int[n];
        String[] labels = new String[n];
        int i = 0;
        List<Integer> years = cols.getYears();
        for (int yearIdx = 0; yearIdx < years.size(); yearIdx++) {
            int year = years.get(yearIdx);
            for (int month = 1; month <= ModelProdSalesLayout.MONTHS_PER_YEAR; month++) {
                for (int w = 0; w < ModelProdSalesLayout.WEEKS_PER_MONTH; w++) {
                    arr[i] = cols.weekCol(yearIdx, month, w);
                    labels[i] = ModelProdSalesLayout.weekHeaderText(year, month, w);
                    i++;
                }
            }
        }
        return new ModelProdSalesWeekAxis(arr, labels);
    }

    /** 由滚动周列直接构造（与产销汇总对齐时使用） */
    public static ModelProdSalesWeekAxis ofArrays(int[] weekCols, String[] weekLabels) {
        if (weekCols == null) {
            weekCols = new int[0];
        }
        if (weekLabels == null) {
            weekLabels = new String[0];
        }
        int n = Math.min(weekCols.length, weekLabels.length);
        return new ModelProdSalesWeekAxis(
                Arrays.copyOf(weekCols, n),
                Arrays.copyOf(weekLabels, n));
    }

    public int size() {
        return weekCols.length;
    }

    public int colAt(int weekIndex) {
        if (weekIndex < 0 || weekIndex >= weekCols.length) {
            return -1;
        }
        return weekCols[weekIndex];
    }

    public String weekLabelAt(int weekIndex) {
        if (weekIndex < 0 || weekIndex >= weekLabels.length) {
            return null;
        }
        return weekLabels[weekIndex];
    }

    public int indexOfCol(int col0) {
        for (int i = 0; i < weekCols.length; i++) {
            if (weekCols[i] == col0) {
                return i;
            }
        }
        return -1;
    }

    int[] weekColsCopy() {
        return Arrays.copyOf(weekCols, weekCols.length);
    }
}
