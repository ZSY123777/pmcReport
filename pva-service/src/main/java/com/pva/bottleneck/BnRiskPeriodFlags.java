package com.pva.bottleneck;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
/**
 * 风险判定辅助行：按执行当日标记周/月列类型。
 * 1=一个月内周区间；2=其余周区间；3=月份列。
 */
public final class BnRiskPeriodFlags {

    static final int KIND_EMERGENCY_WEEK = 1;
    static final int KIND_HIGH_WEEK = 2;
    static final int KIND_MONTH = 3;

    private static final int EMERGENCY_DAYS = 30;

    private BnRiskPeriodFlags() {
    }

    public interface SheetWriter {
        void write(int layoutCol, int kind);
    }

    public static void writeKindRow(List<String> periodLabels, int weekStartCol, SheetWriter writer) {
        if (periodLabels == null || periodLabels.isEmpty()) {
            return;
        }
        LocalDate today = LocalDate.now();
        LocalDate emergencyEnd = today.plusDays(EMERGENCY_DAYS);
        for (int i = 0; i < periodLabels.size(); i++) {
            String hdr = exportHdr(periodLabels.get(i));
            int kind = classify(hdr, today, emergencyEnd);
            writer.write(weekStartCol + i, kind);
        }
    }

    /**
     * 与瓶颈汇总图例一致：1=从今天起一个月内；2=拆周后的其余周列；3=月份列（潜在风险看 L/T）。
     */
    static int classify(String hdr, LocalDate today, LocalDate emergencyEnd) {
        if (hdr == null || hdr.isEmpty()) {
            return 0;
        }
        BnPeriodRange range = BnPeriodRange.ofLabel(hdr, today);
        if (range != null && BnPeriodUtil.isWeekRangeLabel(hdr)) {
            LocalDate weekStart = range.start;
            LocalDate weekEnd = range.end;
            if (!weekStart.isAfter(emergencyEnd) && !weekEnd.isBefore(today)) {
                return KIND_EMERGENCY_WEEK;
            }
            return KIND_HIGH_WEEK;
        }
        if (BnPeriodUtil.isMonthLabel(hdr) || BnPeriodUtil.parseStoredMonthLabel(hdr) != null) {
            return KIND_MONTH;
        }
        return 0;
    }

    static long daysUntilRangeEnd(String hdr, LocalDate today) {
        LocalDate end = rangeEnd(hdr, today);
        if (end == null) {
            return Long.MAX_VALUE;
        }
        return ChronoUnit.DAYS.between(today, end);
    }

    private static LocalDate rangeEnd(String hdr, LocalDate today) {
        int p = hdr.indexOf('`');
        if (p <= 0) {
            LocalDate month = BnPeriodUtil.parseStoredMonthLabel(hdr);
            return month == null ? null : month.withDayOfMonth(month.lengthOfMonth());
        }
        LocalDate start = BnPeriodRange.parseMonthDayToken(hdr.substring(0, p).trim(), today);
        LocalDate end = BnPeriodRange.parseMonthDayToken(hdr.substring(p + 1).trim(), today);
        if (start == null || end == null) {
            return null;
        }
        if (end.isBefore(start)) {
            end = end.plusYears(1);
        }
        return end;
    }

    private static String exportHdr(String label) {
        return BnPeriodUtil.exportRangeLabel(BnPeriodUtil.normalizeStoredLabel(label));
    }
}
