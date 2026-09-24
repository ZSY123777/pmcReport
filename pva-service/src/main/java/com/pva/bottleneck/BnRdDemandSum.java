package com.pva.bottleneck;

import java.time.LocalDate;
import java.util.List;

/**
 * RD 总需求：六个月总需求 / 总需求列公式（按执行日动态取周列区间）。
 */
final class BnRdDemandSum {

    private BnRdDemandSum() {
    }

    static String sixMonthFormula(int layoutRow, List<? extends BnPeriodLayout.ColLabel> periods) {
        LocalDate today = LocalDate.now();
        return sixMonthFormula(layoutRow, sixMonthStartCol(periods, today), sixMonthEndCol(periods, today));
    }

    static String sixMonthFormula(int layoutRow, int startCol, int endCol) {
        int firstData = BnSheetLayout.RdDemand.FIRST_PERIOD_COL;
        startCol = Math.max(startCol, firstData);
        endCol = Math.max(endCol, startCol);
        if (startCol <= 0 || endCol < startCol) {
            return "0";
        }
        return "SUM(" + BnExcelRef.addr(startCol, layoutRow) + ":" + BnExcelRef.addr(endCol, layoutRow) + ")";
    }

    static String totalFormula(int layoutRow, List<? extends BnPeriodLayout.ColLabel> periods) {
        if (periods.isEmpty()) {
            return "0";
        }
        return totalFormula(layoutRow, periods.get(0).getCol(), periods.get(periods.size() - 1).getCol());
    }

    static String totalFormula(int layoutRow, int firstCol, int lastCol) {
        int firstData = BnSheetLayout.RdDemand.FIRST_PERIOD_COL;
        firstCol = Math.max(firstCol, firstData);
        lastCol = Math.max(lastCol, firstCol);
        if (firstCol <= 0 || lastCol < firstCol) {
            return "0";
        }
        return "SUM(" + BnExcelRef.addr(firstCol, layoutRow) + ":" + BnExcelRef.addr(lastCol, layoutRow) + ")";
    }

    static int sixMonthStartCol(List<? extends BnPeriodLayout.ColLabel> periods, LocalDate today) {
        for (BnPeriodLayout.ColLabel pc : periods) {
            if (periodIncludesOrAfter(pc.getLabel(), today)) {
                return pc.getCol();
            }
        }
        return periods.isEmpty() ? -1 : periods.get(0).getCol();
    }

    static int sixMonthEndCol(List<? extends BnPeriodLayout.ColLabel> periods, LocalDate today) {
        LocalDate limit = today.plusMonths(6).withDayOfMonth(today.plusMonths(6).lengthOfMonth());
        int end = -1;
        for (BnPeriodLayout.ColLabel pc : periods) {
            LocalDate month = BnPeriodUtil.parseStoredMonthLabel(pc.getLabel());
            if (month != null) {
                if (!month.isAfter(limit)) {
                    end = pc.getCol();
                }
                continue;
            }
            LocalDate rangeEnd = parseRangeEnd(pc.getLabel());
            if (rangeEnd != null && !rangeEnd.isAfter(limit)) {
                end = pc.getCol();
            } else if (rangeEnd == null && end < 0) {
                end = pc.getCol();
            }
        }
        if (end < 0 && !periods.isEmpty()) {
            end = periods.get(periods.size() - 1).getCol();
        }
        return end;
    }

    private static boolean periodIncludesOrAfter(String label, LocalDate today) {
        LocalDate month = BnPeriodUtil.parseStoredMonthLabel(label);
        if (month != null) {
            return !month.isBefore(today.withDayOfMonth(1));
        }
        LocalDate end = parseRangeEnd(label);
        if (end != null) {
            return !end.isBefore(today);
        }
        return true;
    }

    private static LocalDate parseRangeEnd(String label) {
        String text = BnPeriodUtil.canonicalPeriodLabel(label);
        int sep = BnPeriodUtil.indexOfRangeSeparator(text);
        if (sep < 0) {
            return null;
        }
        String right = text.substring(sep + 1).trim();
        String[] parts = right.split("/");
        if (parts.length != 2) {
            return null;
        }
        try {
            int month = Integer.parseInt(parts[0]);
            int day = Integer.parseInt(parts[1]);
            int year = LocalDate.now().getYear();
            LocalDate d = LocalDate.of(year, month, day);
            if (d.isBefore(LocalDate.now().minusMonths(6))) {
                d = d.plusYears(1);
            }
            return d;
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
