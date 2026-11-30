package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;

/**
 * 数值版尾部/周列计算：一律读输出表已写入的单元格（对齐 VBA {@code CalcTail*} 系列）。
 */
public final class BottleneckTailValueCalc {

    private BottleneckTailValueCalc() {
    }

    /** 对齐 {@code CalcTailLtDemandValue} */
    public static double ltDemand(Sheet wsOut, int mainR, int otherR, int periodEndCol, boolean includeOther,
                                   BottleneckOutputColumnMap cols) {
        if (periodEndCol < BottleneckConstants.COL_WEEK_START) {
            return 0;
        }
        double ltMat = BottleneckTailGapDaysCalc.parseFirstLtValue(wsOut, mainR, BottleneckConstants.COL_LT);
        double s = 0;
        for (int col = BottleneckConstants.COL_WEEK_START; col <= periodEndCol; col++) {
            double ltWk = BottleneckExcelUtils.cellDouble(wsOut, BottleneckConstants.ROW_LT_DAYS - 1, col - 1);
            if (ltWk < ltMat) {
                s += BottleneckExcelUtils.cellDouble(wsOut, mainR - 1, col - 1);
                if (includeOther) {
                    s += BottleneckExcelUtils.cellDouble(wsOut, otherR - 1, col - 1);
                }
            }
        }
        return s;
    }

    /** 对齐 {@code CalcTailRdAllSumValue} */
    public static double rdAllSum(Sheet wsOut, int mainR, int ordR, BottleneckOutputColumnMap cols) {
        double s = 0;
        for (int r = mainR; r <= ordR; r++) {
            s += BottleneckExcelUtils.cellDouble(wsOut, r - 1, cols.rdStk() - 1)
                    + BottleneckExcelUtils.cellDouble(wsOut, r - 1, cols.rdOpen() - 1)
                    + BottleneckExcelUtils.cellDouble(wsOut, r - 1, cols.rdOpr() - 1);
        }
        return s;
    }

    /** 对齐 {@code CeilMoqQtyValue} */
    public static double ceilMoqQty(double qty, double moq) {
        double q = Math.ceil(Math.abs(qty));
        if (moq > 0) {
            return Math.ceil(q / moq) * moq;
        }
        return q;
    }

    /**
     * 对齐 {@code CalcTailReplenQtyValue}。
     * @return 文本状态（ok/无/…）或数值；null 表示不写
     */
    public static Object replenQty(double projRepl, double totalRepl, double moq, double projLt) {
        if (projRepl < 0 && totalRepl < 0) {
            return ceilMoqQty(Math.max(projRepl, totalRepl), moq);
        }
        if (projRepl > 0 && totalRepl < 0) {
            if (-totalRepl < projLt) {
                return "总需求差异较大";
            }
            return ceilMoqQty(projLt, moq);
        }
        if (projRepl > 0 && totalRepl > 0) {
            return "ok";
        }
        if (projRepl == 0) {
            if (totalRepl == 0) {
                return "缺料/待料/待确认";
            }
            return "无";
        }
        return "ok";
    }

    /**
     * 对齐公式版 {@link BottleneckFormulaBuilder#tailStockKitQty} / VBA 数值路径。
     * 用量为 0 时写 0（模板千分位格式显示为「-」）。
     * 互替分组用量只取套内首行。
     */
    public static double stockKitQty(Sheet wsOut, int mainR, int otherR, int ordR, BottleneckOutputColumnMap cols) {
        double effQty = 0;
        int lastModelR = Math.max(mainR, otherR - 1);
        for (int r = mainR; r <= lastModelR; r++) {
            effQty += BottleneckExcelUtils.cellDouble(wsOut, r - 1, cols.qty() - 1);
        }
        if (effQty == 0) {
            return 0;
        }
        double stkSum = 0;
        for (int r = mainR; r <= ordR; r++) {
            stkSum += BottleneckExcelUtils.cellDouble(wsOut, r - 1, cols.rdStk() - 1);
        }
        return stkSum / effQty;
    }

    public static void writeReplenQtyCell(Sheet wsOut, int rowIdx, int colIdx,
                                          double projRepl, double totalRepl, double moq, double projLt) {
        writeReplenQtyCell(wsOut, rowIdx, colIdx, projRepl, totalRepl, moq, projLt, false);
    }

    public static void writeReplenQtyCell(Sheet wsOut, int rowIdx, int colIdx,
                                          double projRepl, double totalRepl, double moq, double projLt,
                                          boolean preserveFormula) {
        Object v = replenQty(projRepl, totalRepl, moq, projLt);
        if (v instanceof String) {
            BottleneckExcelUtils.setCellString(wsOut, rowIdx, colIdx, (String) v, preserveFormula);
        } else if (v instanceof Double) {
            BottleneckExcelUtils.setCellNumeric(wsOut, rowIdx, colIdx, (Double) v, preserveFormula);
        }
    }
}
