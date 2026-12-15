package com.pva.arrivalplanbitable;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/** 导出文件名：到料明细-结果yyyyMMdd01（定时 8:00→01、12:00→02；手工按当日成功次数递增）。 */
public final class ArrivalPlanBitableExportNames {

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd");

    private ArrivalPlanBitableExportNames() {
    }

    public static String baseName(LocalDate day, int sequenceOfDay) {
        int seq = Math.max(1, Math.min(99, sequenceOfDay));
        return "到料明细-结果" + day.format(DAY) + String.format("%02d", seq);
    }

    public static String xlsxName(LocalDate day, int sequenceOfDay) {
        return baseName(day, sequenceOfDay) + ".xlsx";
    }

    /**
     * 群通知 Excel 序号：8 点定时固定 01，12 点定时固定 02；其余（手工提取等）用当日已成功次数。
     */
    public static int notifySequence(String triggerType, String triggeredBy, int successfulSyncCountToday) {
        if ("schedule".equalsIgnoreCase(triggerType) && triggeredBy != null) {
            if (triggeredBy.endsWith("08:00")) {
                return 1;
            }
            if (triggeredBy.endsWith("12:00")) {
                return 2;
            }
        }
        return Math.max(1, successfulSyncCountToday);
    }
}