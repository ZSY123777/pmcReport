package com.pva.proddemand;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 与页面 linkDetailGrid / writePo 同一套：已过去的周取 Real Input，
 * 未到的周取 Plan Input × 良率。有值才返回，没有则 null（格子继续走公式）。
 */
final class PpPlanOutputValues {

    private PpPlanOutputValues() {
    }

    static BigDecimal compute(int weekIndex, int cycle, List<Integer> weekCols,
                              Map<Integer, LocalDate> weekDates, LocalDate today,
                              Map<Integer, BigDecimal> pi, Map<Integer, BigDecimal> ri,
                              Map<String, BigDecimal> yields, Map<String, Object> poMeta) {
        if (weekCols == null || weekDates == null || today == null) {
            return null;
        }
        int src = weekIndex + cycle;
        if (src < 0 || src >= weekCols.size()) {
            return null;
        }
        int srcCol = weekCols.get(src);
        LocalDate shifted = weekDates.get(srcCol);
        if (shifted == null) {
            return null;
        }
        if (!shifted.isAfter(today)) {
            return ri == null ? null : ri.get(srcCol);
        }
        BigDecimal n = pi == null ? null : pi.get(srcCol);
        if (n == null) {
            return null;
        }
        BigDecimal y = PpModulePlanInputCalc.yieldAtMeta(yields, poMeta, shifted);
        if (y == null) {
            return null;
        }
        return n.multiply(y);
    }

    static int cycle(Map<String, Object> meta) {
        Integer n = PpModulePlanInputCalc.cycleOf(meta == null ? null : meta.get("ProcessSub"));
        return n == null ? 0 : n;
    }

    static boolean isPlanOutput(PpModuleInputFormulas.RowRef row) {
        return row != null && "PO".equals(row.item);
    }

    static PpModuleInputFormulas.RowRef sibling(List<PpModuleInputFormulas.RowRef> rows,
                                                PpModuleInputFormulas.RowRef self, String item) {
        if (rows == null || self == null || item == null) {
            return null;
        }
        for (PpModuleInputFormulas.RowRef row : rows) {
            if (item.equals(row.item)
                    && self.projectKey.equals(row.projectKey)
                    && self.line.equals(row.line)
                    && self.process.equals(row.process)
                    && sameFactory(self.factory, row.factory)) {
                return row;
            }
        }
        return null;
    }

    private static boolean sameFactory(String a, String b) {
        String x = a == null ? "" : a.trim();
        String y = b == null ? "" : b.trim();
        if (x.isEmpty() && y.isEmpty()) {
            return true;
        }
        if (x.isEmpty() || y.isEmpty()) {
            return false;
        }
        if (x.equalsIgnoreCase(y)) {
            return true;
        }
        return PpFactoryField.isBaselineFactory(x) && PpFactoryField.isBaselineFactory(y);
    }
}
