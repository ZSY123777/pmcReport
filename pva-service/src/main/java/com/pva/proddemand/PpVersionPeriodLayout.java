package com.pva.proddemand;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** 周期表头以所选 {@link PpUploadVersion} 为锚，而非服务器当天日期。 */
final class PpVersionPeriodLayout {

    static final class Context {
        final LocalDate versionDay;
        final int baseYear;
        final boolean prependPriorDec22;

        Context(LocalDate versionDay, int baseYear, boolean prependPriorDec22) {
            this.versionDay = versionDay;
            this.baseYear = baseYear;
            this.prependPriorDec22 = prependPriorDec22;
        }

        List<Map<String, Object>> detailPeriodColumns() {
            return PpFixedPeriodLayout.detailPeriodColumns(baseYear, prependPriorDec22);
        }

        List<Map<String, Object>> yieldPeriodColumns() {
            return PpFixedPeriodLayout.yieldPeriodColumns(baseYear, prependPriorDec22);
        }

        LocalDate periodFoldFrom() {
            return PpWeekWindow.editableFrom(versionDay);
        }

        /** W1/W2 不折叠；W3 起（含 W5）从上一周界起折叠更早周列（与导出一致）。 */
        boolean periodFoldEnabled() {
            return PpUploadVersion.weekOfMonth(versionDay) >= 3;
        }

        int resolveStoredCol(PpPeriodHeader ph) {
            return PpFixedPeriodLayout.resolveStoredCol(ph, baseYear, prependPriorDec22);
        }

        int resolveWeekColNo(LocalDate date) {
            return PpFixedPeriodLayout.colNoForWeekDate(date, baseYear, prependPriorDec22, false);
        }

        int resolveWeekColNoYield(LocalDate date) {
            return PpFixedPeriodLayout.colNoForWeekDate(date, baseYear, prependPriorDec22, true);
        }
    }

    private PpVersionPeriodLayout() {
    }

    static Context fromVersion(String versionNo) {
        if (versionNo == null || versionNo.isBlank()) {
            versionNo = PpUploadVersion.from(java.time.LocalDateTime.now(PpWeekWindow.SHANGHAI));
        }
        LocalDate versionDay = PpUploadVersion.weekPeriodStart(versionNo);
        if (versionDay == null) {
            versionDay = PpWeekWindow.today();
        }
        int baseYear = versionDay.getYear();
        boolean prepend = versionDay.getMonthValue() == 1;
        return new Context(versionDay, baseYear, prepend);
    }

    static void attachGridMeta(Map<String, Object> grid, String versionNo) {
        Context ctx = fromVersion(versionNo);
        grid.put("layoutBaseYear", ctx.baseYear);
        grid.put("versionWeekStart", ctx.versionDay.toString());
        LocalDate foldFrom = ctx.periodFoldFrom();
        if (foldFrom != null) {
            grid.put("periodFoldFrom", foldFrom.toString());
        }
        grid.put("periodFoldEnabled", Boolean.valueOf(ctx.periodFoldEnabled()));
    }
}
