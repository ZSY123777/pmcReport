package com.poi.bottleneck.integrate;

import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;
import org.apache.poi.ss.usermodel.Sheet;

/** 数值版：周表头第 1 行累积天数（对齐宏 UDF 语义，用 Java 算值落盘） */
public final class BottleneckWeekLtDaysValues {

    private BottleneckWeekLtDaysValues() {
    }

    public static void writeFromHeaders(Sheet wsOut, int weekCnt) {
        writeFromHeaders(wsOut, BottleneckConstants.COL_WEEK_START, weekCnt);
    }

    public static void writeFromHeaders(Sheet wsOut, int weekStart, int weekCnt) {
        if (wsOut == null || weekCnt < 1 || weekStart < 1) {
            return;
        }
        for (int w = 1; w <= weekCnt; w++) {
            writeAtColumn(wsOut, weekStart + w - 1);
        }
    }

    /** 按第 2 行表头算出累积天数并落数值 */
    public static void writeAtColumn(Sheet wsOut, int outCol) {
        if (wsOut == null || outCol < 1) {
            return;
        }
        double days = BottleneckPlanWeekHdr.cumDaysAt(wsOut, outCol);
        BottleneckExcelUtils.setCellNumeric(wsOut, BottleneckConstants.ROW_LT_DAYS - 1, outCol - 1, days);
    }
}
