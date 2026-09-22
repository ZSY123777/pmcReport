package com.pva.bottleneck;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** 周表头第 1 行累积天数（数值版，对齐 poi BottleneckPlanWeekHdr.cumDaysAt）。 */
public final class BnWeekLtDays {

    private static final Pattern RANGE_PART = Pattern.compile("^(\\d{1,2})/(\\d{1,2})$");

    private BnWeekLtDays() {
    }

    public static void writeRow(List<String> periodLabels, SheetWriter writer) {
        if (periodLabels == null || periodLabels.isEmpty()) {
            return;
        }
        double[] cum = cumulativeDays(periodLabels);
        for (int w = 0; w < cum.length; w++) {
            writer.write(BnOutLayout.COL_WEEK_START + w, cum[w]);
        }
    }

    public interface SheetWriter {
        void write(int layoutCol, double days);
    }

    static double[] cumulativeDays(List<String> periodLabels) {
        double[] out = new double[periodLabels.size()];
        for (int i = 0; i < periodLabels.size(); i++) {
            String hdr = exportHdr(periodLabels.get(i));
            double span = periodSpanDays(hdr);
            if (i == 0) {
                out[i] = span;
            } else {
                String prev = exportHdr(periodLabels.get(i - 1));
                out[i] = span + (isPeriodHdr(prev) ? out[i - 1] : 0);
            }
        }
        return out;
    }

    private static String exportHdr(String label) {
        return BnPeriodUtil.exportRangeLabel(BnPeriodUtil.normalizeStoredLabel(label));
    }

    private static boolean isPeriodHdr(String hdr) {
        if (hdr == null || hdr.isEmpty()) {
            return false;
        }
        if (hdr.contains("`") || hdr.contains("~")) {
            return true;
        }
        return BnPeriodUtil.isMonthLabel(hdr) || BnPeriodUtil.parseStoredMonthLabel(hdr) != null;
    }

    private static double periodSpanDays(String hdr) {
        if (hdr == null || hdr.isEmpty()) {
            return 0;
        }
        String sep = hdr.contains("`") ? "`" : (hdr.contains("~") ? "~" : null);
        if (sep != null) {
            int p = hdr.indexOf(sep);
            if (p > 0) {
                String a = hdr.substring(0, p).trim();
                String b = hdr.substring(p + sep.length()).trim();
                LocalDate d1 = parseMd(a);
                LocalDate d2 = parseMd(b);
                if (d1 != null && d2 != null && !d2.isBefore(d1)) {
                    return ChronoUnit.DAYS.between(d1, d2) + 1;
                }
            }
            return 0;
        }
        LocalDate month = BnPeriodUtil.parseStoredMonthLabel(hdr);
        if (month != null) {
            return month.lengthOfMonth();
        }
        return 0;
    }

    private static LocalDate parseMd(String token) {
        Matcher m = RANGE_PART.matcher(token.trim());
        if (!m.matches()) {
            return null;
        }
        int month = Integer.parseInt(m.group(1));
        int day = Integer.parseInt(m.group(2));
        int year = LocalDate.now().getYear();
        try {
            return LocalDate.of(year, month, day);
        } catch (Exception e) {
            return null;
        }
    }
}
