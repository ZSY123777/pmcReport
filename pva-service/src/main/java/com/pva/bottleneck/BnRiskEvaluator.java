package com.pva.bottleneck;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

/**
 * 分机种/汇总风险：只看投产缺口（分配后总缺口）。
 * 1. 与 [今天, 今天+30天] 相交的周为负 → 紧急停线（不看 L/T）
 * 2. 否则其余周为负 → 高风险预警（拆周缺料，不看 L/T）
 * 3. 否则月份列为负且落在今天+L/T 内 → 潜在风险监控
 */
public final class BnRiskEvaluator {

    private BnRiskEvaluator() {
    }

    public static String evaluate(List<String> periodLabels, Map<String, BigDecimal> gapByPeriod, Integer ltDays) {
        return evaluate(periodLabels, gapByPeriod, ltDays, LocalDate.now());
    }

    public static String evaluate(List<String> periodLabels, Map<String, BigDecimal> gapByPeriod, int ltDays) {
        return evaluate(periodLabels, gapByPeriod, Integer.valueOf(ltDays), LocalDate.now());
    }

    static String evaluate(List<String> periodLabels, Map<String, BigDecimal> gapByPeriod, Integer ltDays,
                           LocalDate today) {
        if (periodLabels == null || periodLabels.isEmpty() || gapByPeriod == null || gapByPeriod.isEmpty()) {
            return "";
        }
        int lt = ltDays == null ? 0 : Math.max(0, ltDays);
        LocalDate emergencyEnd = today.plusDays(30);
        LocalDate ltHorizon = today.plusDays(lt);

        for (int i = 0; i < periodLabels.size(); i++) {
            if (!countsForRisk(periodLabels.get(i), gapByPeriod, today, ltHorizon)) {
                continue;
            }
            String hdr = exportHdr(periodLabels.get(i));
            if (BnRiskPeriodFlags.classify(hdr, today, emergencyEnd) == BnRiskPeriodFlags.KIND_EMERGENCY_WEEK) {
                return "紧急停线风险";
            }
        }
        for (int i = 0; i < periodLabels.size(); i++) {
            if (!countsForRisk(periodLabels.get(i), gapByPeriod, today, ltHorizon)) {
                continue;
            }
            String hdr = exportHdr(periodLabels.get(i));
            if (BnRiskPeriodFlags.classify(hdr, today, emergencyEnd) == BnRiskPeriodFlags.KIND_HIGH_WEEK) {
                return "高风险预警";
            }
        }
        for (int i = 0; i < periodLabels.size(); i++) {
            if (!countsForRisk(periodLabels.get(i), gapByPeriod, today, ltHorizon)) {
                continue;
            }
            String hdr = exportHdr(periodLabels.get(i));
            if (BnRiskPeriodFlags.classify(hdr, today, emergencyEnd) == BnRiskPeriodFlags.KIND_MONTH) {
                return "潜在风险监控";
            }
        }
        return "";
    }

    /**
     * 周列：缺口为负即计入（拆周不看 L/T）。
     * 月列：缺口为负，且该列没有整段落在今天+L/T 之后。
     */
    private static boolean countsForRisk(String label, Map<String, BigDecimal> gapByPeriod,
                                         LocalDate today, LocalDate ltHorizon) {
        if (!isNegative(gapByPeriod.get(label))) {
            return false;
        }
        String hdr = exportHdr(label);
        if (BnPeriodUtil.isWeekRangeLabel(hdr)) {
            return true;
        }
        return columnReachesLt(hdr, today, ltHorizon);
    }

    private static boolean columnReachesLt(String hdr, LocalDate today, LocalDate ltHorizon) {
        BnPeriodRange range = BnPeriodRange.ofLabel(hdr, today);
        if (range != null) {
            return !range.start.isAfter(ltHorizon);
        }
        LocalDate month = BnPeriodUtil.parseStoredMonthLabel(hdr);
        if (month == null) {
            month = BnPeriodUtil.parseStoredMonthLabel(BnPeriodUtil.normalizeStoredLabel(hdr));
        }
        if (month == null) {
            return false;
        }
        return !month.withDayOfMonth(1).isAfter(ltHorizon);
    }

    private static boolean isNegative(BigDecimal gap) {
        return gap != null && gap.compareTo(BigDecimal.ZERO) < 0;
    }

    /**
     * 与 Sheet 上 {@link BnRiskFormulaLogic#riskLevel} 公式<b>逐条等价</b>的判定。
     *
     * <p>公式用的是「天数行」累计天数：第 i 列天数 = 第 i 列结束日 − 首列开始日 + 1。
     * 三档分别是：周列且 {@code 天数<=30} → 紧急停线；其余周列为负 → 高风险（拆周，不看 L/T）；
     * 月列且 {@code 天数<=L/T} → 潜在风险（按此优先级取第一个命中）。</p>
     *
     * <p><b>为什么需要这一个</b>：瓶颈汇总是否收某个料号，原先用另一套「L/T 覆盖列」口径判断，
     * 与 Sheet 公式的「累计天数」口径并不等价。两边不一致时，就会出现
     * 「有底色、没文字」或「进了瓶颈汇总但备注为空」。用同一口径即可根除。</p>
     */
    static String evaluateLikeSheetFormula(List<String> periodLabels, Map<String, BigDecimal> gapByPeriod,
                                           Integer ltDays) {
        return evaluateLikeSheetFormula(periodLabels, gapByPeriod, ltDays, LocalDate.now());
    }

    static String evaluateLikeSheetFormula(List<String> periodLabels, Map<String, BigDecimal> gapByPeriod,
                                           Integer ltDays, LocalDate today) {
        if (periodLabels == null || periodLabels.isEmpty() || gapByPeriod == null || gapByPeriod.isEmpty()) {
            return "";
        }
        int lt = ltDays == null ? 0 : Math.max(0, ltDays);
        long cumulativeDays = 0;
        boolean emergency = false;
        boolean high = false;
        boolean potential = false;
        for (String label : periodLabels) {
            String hdr = exportHdr(label);
            BnPeriodRange range = BnPeriodRange.ofLabel(hdr, today);
            if (range == null) {
                continue;
            }
            boolean week = BnPeriodUtil.isWeekRangeLabel(hdr);
            boolean month = !week && BnPeriodUtil.isMonthLabel(hdr);
            cumulativeDays += ChronoUnit.DAYS.between(range.start, range.end) + 1;
            if (!isNegative(gapByPeriod.get(label))) {
                continue;
            }
            if (week) {
                if (cumulativeDays <= 30) {
                    emergency = true;
                }
                // 拆周：周列缺口为负即高风险，L/T 很短也不丢掉
                high = true;
            } else if (month && cumulativeDays <= lt) {
                potential = true;
            }
        }
        if (emergency) {
            return "紧急停线风险";
        }
        if (high) {
            return "高风险预警";
        }
        return potential ? "潜在风险监控" : "";
    }

    private static String exportHdr(String label) {
        return BnPeriodUtil.exportRangeLabel(BnPeriodUtil.normalizeStoredLabel(label));
    }
}
