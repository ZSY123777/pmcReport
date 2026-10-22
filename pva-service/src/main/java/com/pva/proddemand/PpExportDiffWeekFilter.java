package com.pva.proddemand;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 导出「较上一版变动差异」时：版本周起点之后，且该周确有数量差。 */
final class PpExportDiffWeekFilter {

    private PpExportDiffWeekFilter() {
    }

    static Filtered filter(List<String> weekKeys, List<String> weekLabels, List<Map<String, Object>> diffRows,
                           LocalDate minWeek) {
        List<String> keys = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        if (weekKeys == null) {
            return new Filtered(keys, labels);
        }
        for (int i = 0; i < weekKeys.size(); i++) {
            String key = weekKeys.get(i);
            if (!weekVisible(key, minWeek) || !inCurrentAndNextMonth(key)) {
                continue;
            }
            if (!weekHasDiff(diffRows, key)) {
                continue;
            }
            keys.add(key);
            labels.add(weekLabels != null && i < weekLabels.size() ? weekLabels.get(i) : key);
        }
        return new Filtered(keys, labels);
    }

    /** 今天 2026/10/22 时只留 10 月四周和 11 月四周。 */
    static boolean inCurrentAndNextMonth(String weekKey) {
        if (weekKey == null || !weekKey.startsWith("W")) {
            return true;
        }
        try {
            LocalDate day = LocalDate.parse(weekKey.substring(1));
            LocalDate start = PpWeekWindow.today().withDayOfMonth(1);
            LocalDate end = start.plusMonths(2);
            return !day.isBefore(start) && day.isBefore(end);
        } catch (Exception e) {
            return true;
        }
    }

    static boolean weekVisible(String weekKey, LocalDate minWeek) {
        if (minWeek == null || weekKey == null || !weekKey.startsWith("W")) {
            return true;
        }
        try {
            return !LocalDate.parse(weekKey.substring(1)).isBefore(minWeek);
        } catch (Exception e) {
            return true;
        }
    }

    @SuppressWarnings("unchecked")
    static boolean weekHasDiff(List<Map<String, Object>> rows, String weekKey) {
        if (rows == null) {
            return false;
        }
        for (Map<String, Object> row : rows) {
            if (!(row.get("weekCells") instanceof Map)) {
                continue;
            }
            Object cell = ((Map<String, Object>) row.get("weekCells")).get(weekKey);
            if (!(cell instanceof Map)) {
                continue;
            }
            Object delta = ((Map<String, Object>) cell).get("diff");
            if (delta instanceof BigDecimal && ((BigDecimal) delta).signum() != 0) {
                return true;
            }
        }
        return false;
    }

    static final class Filtered {
        final List<String> weekKeys;
        final List<String> weekLabels;

        Filtered(List<String> weekKeys, List<String> weekLabels) {
            this.weekKeys = weekKeys;
            this.weekLabels = weekLabels;
        }
    }
}
