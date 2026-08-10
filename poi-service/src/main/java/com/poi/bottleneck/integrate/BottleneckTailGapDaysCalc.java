package com.poi.bottleneck.integrate;



import com.poi.bottleneck.BottleneckConstants;

import com.poi.bottleneck.BottleneckExcelUtils;

import org.apache.poi.ss.usermodel.Sheet;



/**

 * 对齐 VBA {@code CalcTailGapDaysValue} / 公式版 {@link BottleneckFormulaBuilder#tailGapDays}：

 * 读输出表「第 1 行累积天数 + 订单缺口行」已算好的数值。

 * <ul>

 *   <li>缺口行有负数 → 取对应周列天数的最小值 − L/T</li>

 *   <li>无负数 → 取第 1 行天数最大值 − L/T（不得直接为 0）</li>

 * </ul>

 */

public final class BottleneckTailGapDaysCalc {



    private BottleneckTailGapDaysCalc() {

    }



    public static double compute(BottleneckIntegrateContext ctx, Sheet wsOut, BottleneckOutputColumnMap cols,

                                  int mainR, int ordR, int periodEndCol, BottleneckMaterialItem mat) {

        if (ctx == null || ctx.getColGapDays() < 1 || wsOut == null) {

            return 0;

        }

        int endCol = normalizePeriodEnd(periodEndCol);

        int ltCol = cols == null ? BottleneckConstants.COL_LT : cols.lt();

        double ltMat = parseFirstLtValue(wsOut, mainR, ltCol);

        if (hasNegativeOrdGap(wsOut, ordR, endCol)) {

            return minLtDaysWhereOrdNegative(wsOut, ordR, endCol) - ltMat;

        }

        return maxLtDays(wsOut, endCol) - ltMat;

    }



    /** 对齐公式 COUNTIF(缺口行,"&lt;0")&gt;0 */

    static boolean hasNegativeOrdGap(Sheet wsOut, int ordR, int periodEndCol) {

        int ordRow0 = ordR - 1;

        for (int col = BottleneckConstants.COL_WEEK_START; col <= periodEndCol; col++) {

            if (BottleneckExcelUtils.cellDouble(wsOut, ordRow0, col - 1) < 0) {

                return true;

            }

        }

        return false;

    }



    /** 对齐 AGGREGATE(15,6, 天数行/(缺口行&lt;0)) → MIN(FILTER(天数行, 缺口&lt;0)) */

    static double minLtDaysWhereOrdNegative(Sheet wsOut, int ordR, int periodEndCol) {

        int ordRow0 = ordR - 1;

        int ltDaysRow0 = BottleneckConstants.ROW_LT_DAYS - 1;

        double minLt = Double.POSITIVE_INFINITY;

        for (int col = BottleneckConstants.COL_WEEK_START; col <= periodEndCol; col++) {

            int col0 = col - 1;

            if (BottleneckExcelUtils.cellDouble(wsOut, ordRow0, col0) < 0) {

                double ltWk = BottleneckExcelUtils.cellDouble(wsOut, ltDaysRow0, col0);

                if (ltWk < minLt) {

                    minLt = ltWk;

                }

            }

        }

        return Double.isInfinite(minLt) ? 0 : minLt;

    }



    /** 对齐 AGGREGATE(4,6, 天数行) → MAX(天数行) */

    static double maxLtDays(Sheet wsOut, int periodEndCol) {

        int ltDaysRow0 = BottleneckConstants.ROW_LT_DAYS - 1;

        double maxLt = 0;

        for (int col = BottleneckConstants.COL_WEEK_START; col <= periodEndCol; col++) {

            double ltWk = BottleneckExcelUtils.cellDouble(wsOut, ltDaysRow0, col - 1);

            if (ltWk > maxLt) {

                maxLt = ltWk;

            }

        }

        return maxLt;

    }



    private static int normalizePeriodEnd(int periodEndCol) {

        if (periodEndCol < BottleneckConstants.COL_WEEK_START) {

            return BottleneckConstants.COL_TAIL_START - 1;

        }

        return periodEndCol;

    }



    /** 对齐 VBA ParseFirstLtValue */

    public static double parseFirstLtValue(Sheet wsOut, int mainR, int ltCol) {

        String raw = BottleneckExcelUtils.cellString(wsOut, mainR - 1, ltCol - 1);

        if (raw.isEmpty()) {

            return 0;

        }

        int nl = raw.indexOf('\n');

        String first = nl >= 0 ? raw.substring(0, nl) : raw;

        return BottleneckExcelUtils.nzDbl(first.trim());

    }

}

