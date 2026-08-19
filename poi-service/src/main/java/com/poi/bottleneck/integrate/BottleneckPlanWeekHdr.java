package com.poi.bottleneck.integrate;



import com.poi.bottleneck.BottleneckConstants;
import com.poi.bottleneck.BottleneckExcelUtils;

import com.poi.util.LPlanWeekHeaderKeys;

import org.apache.poi.ss.usermodel.Cell;

import org.apache.poi.ss.usermodel.CellType;

import org.apache.poi.ss.usermodel.DataFormatter;

import org.apache.poi.ss.usermodel.DateUtil;

import org.apache.poi.ss.usermodel.Row;

import org.apache.poi.ss.usermodel.Sheet;



import java.time.LocalDate;

import java.util.Locale;

import java.util.regex.Matcher;

import java.util.regex.Pattern;



/**

 * 对齐 VBA {@code PlanWeekHdrTextAt} / {@code FormatPlanWeekHdrFromCell} /

 * {@code NormalizeOutputWeekHdrText} / {@code WriteWeekHdrCell}。

 */

public final class BottleneckPlanWeekHdr {



    private static final Pattern ABB_MONTH = Pattern.compile("^[a-z]{3}-\\d{1,2}$", Pattern.CASE_INSENSITIVE);

    private static final String[] MONTH_ABBR = {

            "jan", "feb", "mar", "apr", "may", "jun",

            "jul", "aug", "sep", "oct", "nov", "dec"

    };

    private static final DataFormatter DATA_FORMATTER = new DataFormatter(Locale.ROOT);



    private BottleneckPlanWeekHdr() {

    }



    /** 对齐 {@code PlanWeekHdrTextAt} */

    public static String textAt(Sheet ws, int hdrRow1, int col1) {

        return formatPlanWeekHdrFromCell(ws, hdrRow1, col1);

    }



    /**

     * 对齐 VBA {@code FindPlanWeekStartCol}：{@code Len(PlanWeekHdrTextAt(...)) > 0}。

     */

    public static boolean columnLooksLikeWeek(Sheet ws, int hdrRow1, int col1) {

        return !textAt(ws, hdrRow1, col1).isEmpty();

    }



    public static boolean isPlanWeekHeaderText(String hdr) {

        if (hdr == null || hdr.isEmpty()) {

            return false;

        }

        String h = BottleneckExcelUtils.normHdr(hdr);

        if (weekHdrSeparatorPos(h) > 0) {

            return true;

        }

        if (isChineseMonthHdrText(h)) {

            return true;

        }

        if (isYmdMonthHdrText(h)) {

            return true;

        }

        if (isAbbMonthHdrText(h)) {

            return true;

        }

        return LPlanWeekHeaderKeys.isApiWeekAnchorKey(h);

    }



    /** 对齐 VBA {@code NormalizeOutputWeekHdrText}（供版式表头检测等） */

    public static String normalizeOutputWeekHdrText(String hdr) {

        String s = hdr == null ? "" : hdr.trim();

        if (s.isEmpty()) {

            return "";

        }

        String fromSerial = tryFormatExcelDateSerial(s);

        if (!fromSerial.isEmpty()) {

            return fromSerial;

        }

        if (weekHdrSeparatorPos(s) > 0) {

            return s;

        }

        String conv = convertChineseMonthHdrToYmd(s);

        if (!conv.isEmpty()) {

            return conv;

        }

        if (isAbbMonthHdrText(s) || isYmdMonthHdrText(s)) {
            int[] yr = {0};
            int[] mo = {0};
            if (parseMonthHdrParts(s, yr, mo)) {
                return formatMonthHdrFromDate(yr[0], mo[0]);
            }
            return s;
        }

        return s;

    }



    private static String formatPlanWeekHdrFromCell(Sheet ws, int hdrRow1, int col1) {

        if (ws == null || hdrRow1 < 1 || col1 < 1) {

            return "";

        }

        Row row = ws.getRow(hdrRow1 - 1);

        if (row == null) {

            return "";

        }

        Cell cell = row.getCell(col1 - 1);

        if (cell == null) {

            return "";

        }

        if (cell.getCellType() == CellType.STRING) {

            String s = cell.getStringCellValue().trim();

            if (isAbbMonthHdrText(s)) {

                return normalizeOutputWeekHdrText(s);

            }

        }

        String fromValue = tryFormatExcelDateSerialFromCell(cell);

        if (!fromValue.isEmpty()) {

            return fromValue;

        }

        String s = rawValue2AsString(cell);

        if (s.isEmpty()) {

            s = DATA_FORMATTER.formatCellValue(cell).trim();

        }

        return normalizeOutputWeekHdrText(s);

    }



    private static String rawValue2AsString(Cell cell) {

        if (cell.getCellType() == CellType.STRING) {

            return cell.getStringCellValue().trim();

        }

        if (cell.getCellType() == CellType.NUMERIC) {

            double d = cell.getNumericCellValue();

            if (d == Math.floor(d) && !Double.isInfinite(d)) {

                return String.valueOf((long) d);

            }

            return String.valueOf(d);

        }

        if (cell.getCellType() == CellType.BOOLEAN) {

            return String.valueOf(cell.getBooleanCellValue());

        }

        if (cell.getCellType() == CellType.FORMULA) {

            try {

                if (cell.getCachedFormulaResultType() == CellType.STRING) {

                    return cell.getStringCellValue().trim();

                }

                if (cell.getCachedFormulaResultType() == CellType.NUMERIC) {

                    double d = cell.getNumericCellValue();

                    if (d == Math.floor(d) && !Double.isInfinite(d)) {

                        return String.valueOf((long) d);

                    }

                    return String.valueOf(d);

                }

            } catch (Exception ignored) {

                return "";

            }

        }

        return "";

    }



    private static String tryFormatExcelDateSerialFromCell(Cell cell) {

        if (cell.getCellType() == CellType.NUMERIC) {

            double n = cell.getNumericCellValue();

            if (n > 20000 && n < 80000) {

                LocalDate d = DateUtil.getLocalDateTime(n).toLocalDate();

                return formatMonthHdrFromDate(d.getYear(), d.getMonthValue());

            }

            if (DateUtil.isCellDateFormatted(cell)) {

                LocalDate d = cell.getLocalDateTimeCellValue().toLocalDate();

                return formatMonthHdrFromDate(d.getYear(), d.getMonthValue());

            }

        }

        return "";

    }



    private static String tryFormatExcelDateSerial(String v) {

        if (v == null || v.isEmpty()) {

            return "";

        }

        if (isAbbMonthHdrText(v)) {

            int[] yr = {0};

            int[] mo = {0};

            if (parseMonthHdrParts(v, yr, mo)) {

                return formatMonthHdrFromDate(yr[0], mo[0]);

            }

            return "";

        }

        try {

            double n = Double.parseDouble(v.replace(",", ""));

            if (n > 20000 && n < 80000) {

                LocalDate d = DateUtil.getLocalDateTime(n).toLocalDate();

                return formatMonthHdrFromDate(d.getYear(), d.getMonthValue());

            }

        } catch (NumberFormatException ignored) {

            // not numeric

        }

        return "";

    }



    private static String formatMonthHdrFromDate(int year, int month) {

        if (month < 1 || month > 12) {

            return "";

        }

        return monthAbbrTitle(month) + "-" + String.format(Locale.ROOT, "%02d", year % 100);

    }



    private static boolean parseMonthHdrParts(String hdr, int[] yrOut, int[] moOut) {

        String t = hdr.trim().toLowerCase(Locale.ROOT);

        if (t.isEmpty() || weekHdrSeparatorPos(t) > 0) {

            return false;

        }

        int p = t.indexOf('-');

        if (p == 3 && t.length() >= 5) {

            int mo = monthNumFromAbbr(t.substring(0, 3));

            if (mo > 0) {

                try {

                    int y2 = Integer.parseInt(t.substring(p + 1).trim());

                    if (y2 < 100) {

                        y2 += 2000;

                    }

                    yrOut[0] = y2;

                    moOut[0] = mo;

                    return true;

                } catch (NumberFormatException ignored) {

                    return false;

                }

            }

        }

        int p1 = t.indexOf('/');

        int p2 = t.indexOf('/', p1 + 1);

        if (p1 < 1 || p2 < p1 + 1) {

            return false;

        }

        try {

            int yr = Integer.parseInt(t.substring(0, p1).trim());

            if (yr < 100) {

                yr += 2000;

            }

            int mo = Integer.parseInt(t.substring(p1 + 1, p2).trim());

            if (mo < 1 || mo > 12) {

                return false;

            }

            yrOut[0] = yr;

            moOut[0] = mo;

            return true;

        } catch (NumberFormatException e) {

            return false;

        }

    }



    private static String convertChineseMonthHdrToYmd(String hdr) {

        if (!isChineseMonthHdrText(hdr)) {

            return "";

        }

        String s = stripChineseMonthHdrDigits(hdr.trim());

        int pY = s.indexOf('年');

        int pM = s.indexOf('月');

        if (pY < 1 || pM <= pY) {

            return "";

        }

        try {

            int yr = Integer.parseInt(s.substring(0, pY).trim());

            if (yr < 100) {

                yr += 2000;

            }

            int mo = Integer.parseInt(s.substring(pY + 1, pM).trim());

            if (mo < 1 || mo > 12) {

                return "";

            }

            return formatMonthHdrFromDate(yr, mo);

        } catch (NumberFormatException e) {

            return "";

        }

    }



    private static String stripChineseMonthHdrDigits(String hdr) {

        StringBuilder out = new StringBuilder();

        for (int i = 0; i < hdr.length(); i++) {

            char ch = hdr.charAt(i);

            if (ch >= '0' && ch <= '9') {

                out.append(ch);

            } else if (ch == '年' || ch == '月') {

                out.append(ch);

            }

        }

        return out.toString();

    }



    private static int weekHdrSeparatorPos(String hdr) {

        int p = hdr.indexOf('~');

        if (p >= 0) {

            return p + 1;

        }

        p = hdr.indexOf('`');

        if (p >= 0) {

            return p + 1;

        }

        p = hdr.indexOf('\uFF5E');

        return p >= 0 ? p + 1 : 0;

    }



    private static boolean isChineseMonthHdrText(String hdr) {

        return hdr.contains("年") && hdr.contains("月");

    }



    private static boolean isYmdMonthHdrText(String hdr) {

        if (weekHdrSeparatorPos(hdr) > 0) {

            return false;

        }

        int p1 = hdr.indexOf('/');

        if (p1 < 1) {

            return false;

        }

        int p2 = hdr.indexOf('/', p1 + 1);

        if (p2 < p1 + 1) {

            return false;

        }

        try {

            int yr = Integer.parseInt(hdr.substring(0, p1).trim());

            if (yr < 100) {

                yr += 2000;

            }

            return yr >= 100 || yr >= 20;

        } catch (NumberFormatException e) {

            return false;

        }

    }



    private static boolean isAbbMonthHdrText(String hdr) {

        String t = hdr.toLowerCase(Locale.ROOT).trim();

        if (weekHdrSeparatorPos(t) > 0) {

            return false;

        }

        if (!ABB_MONTH.matcher(t).matches()) {

            return false;

        }

        int p = t.indexOf('-');

        if (p != 3) {

            return false;

        }

        try {

            int yr = Integer.parseInt(t.substring(p + 1));

            return yr >= 0 && yr <= 99;

        } catch (NumberFormatException e) {

            return false;

        }

    }



    private static int monthNumFromAbbr(String abbr) {

        String a = abbr.toLowerCase(Locale.ROOT);

        for (int i = 0; i < MONTH_ABBR.length; i++) {

            if (MONTH_ABBR[i].equals(a)) {

                return i + 1;

            }

        }

        return 0;

    }



    private static String monthAbbrTitle(int month) {

        if (month < 1 || month > 12) {

            return "";

        }

        String s = MONTH_ABBR[month - 1];

        return s.substring(0, 1).toUpperCase(Locale.ROOT) + s.substring(1);

    }

    /** 对齐 VBA {@code BottleneckPeriodSpanDays} / {@code CalcPeriodDaysFromHdrText} */
    public static double periodSpanDaysFromText(String hdr) {
        String norm = normalizeOutputWeekHdrText(hdr);
        if (norm.isEmpty()) {
            return 0;
        }
        if (weekHdrSeparatorPos(norm) > 0) {
            return calcWeekRangeDaysFromHdrText(norm);
        }
        if (isChineseMonthHdrText(norm) || isAbbMonthHdrText(norm) || isYmdMonthHdrText(norm)) {
            return calcMonthDaysFromHdrText(norm);
        }
        return 0;
    }

    public static boolean isPeriodHdrText(String hdr) {
        String norm = normalizeOutputWeekHdrText(hdr);
        if (norm.isEmpty()) {
            return false;
        }
        if (weekHdrSeparatorPos(norm) > 0) {
            return true;
        }
        return isChineseMonthHdrText(norm) || isAbbMonthHdrText(norm) || isYmdMonthHdrText(norm);
    }

    /** 对齐周表头第 1 行累积天数公式（用第 2 行表头文本计算，不依赖公式） */
    public static double cumDaysAt(Sheet wsOut, int outCol) {
        if (wsOut == null || outCol < 1) {
            return 0;
        }
        String hdr = BottleneckExcelUtils.cellString(wsOut, BottleneckConstants.ROW_HDR - 1, outCol - 1);
        if (hdr.isEmpty()) {
            return 0;
        }
        double span = periodSpanDaysFromText(hdr);
        int weekStartCol = firstWeekColOnSheet(wsOut);
        if (outCol <= weekStartCol) {
            return span;
        }
        String prevHdr = "";
        for (int c = outCol - 1; c >= weekStartCol; c--) {
            prevHdr = BottleneckExcelUtils.cellString(wsOut, BottleneckConstants.ROW_HDR - 1, c - 1);
            if (!prevHdr.isEmpty()) {
                break;
            }
        }
        double carry = 0;
        if (!prevHdr.isEmpty() && isPeriodHdrText(prevHdr)) {
            carry = cumDaysAt(wsOut, outCol - 1);
        }
        return span + carry;
    }

    private static int firstWeekColOnSheet(Sheet wsOut) {
        for (int c = BottleneckConstants.COL_WEEK_START; c < BottleneckConstants.COL_TAIL_START; c++) {
            String h = BottleneckExcelUtils.cellString(wsOut, BottleneckConstants.ROW_HDR - 1, c - 1);
            if (!h.isEmpty()) {
                return c;
            }
        }
        return BottleneckConstants.COL_WEEK_START;
    }

    private static double calcMonthDaysFromHdrText(String monthHdr) {
        int[] yr = {0};
        int[] mo = {0};
        if (!parseMonthHdrParts(monthHdr, yr, mo)) {
            return 0;
        }
        java.time.YearMonth ym = java.time.YearMonth.of(yr[0], mo[0]);
        return ym.lengthOfMonth();
    }

    private static double calcWeekRangeDaysFromHdrText(String hdr) {
        int p = weekHdrSeparatorPos(hdr);
        if (p < 2) {
            return 0;
        }
        String a = hdr.substring(0, p - 1).trim();
        String b = hdr.substring(p).trim();
        int[] ma = {0};
        int[] da = {0};
        int[] mb = {0};
        int[] db = {0};
        if (!parseMonthDayPair(a, ma, da) || !parseMonthDayPair(b, mb, db)) {
            return 0;
        }
        int y = java.time.LocalDate.now().getYear();
        java.time.LocalDate d1 = java.time.LocalDate.of(y, ma[0], da[0]);
        java.time.LocalDate d2 = java.time.LocalDate.of(y, mb[0], db[0]);
        if (d2.isBefore(d1)) {
            d2 = java.time.LocalDate.of(y + 1, mb[0], db[0]);
        }
        return java.time.temporal.ChronoUnit.DAYS.between(d1, d2) + 1;
    }

    private static boolean parseMonthDayPair(String s, int[] moOut, int[] dayOut) {
        s = s == null ? "" : s.trim();
        int p = s.indexOf('/');
        if (p < 1) {
            return false;
        }
        try {
            // 支持 M/D 与 Y/M/D
            int p2 = s.indexOf('/', p + 1);
            int mo;
            int dy;
            if (p2 > p) {
                int yr = Integer.parseInt(s.substring(0, p).trim());
                if (yr < 100) {
                    yr += 2000;
                }
                mo = Integer.parseInt(s.substring(p + 1, p2).trim());
                dy = Integer.parseInt(s.substring(p2 + 1).trim());
            } else {
                mo = Integer.parseInt(s.substring(0, p).trim());
                dy = Integer.parseInt(s.substring(p + 1).trim());
            }
            if (mo >= 1 && mo <= 12 && dy >= 1 && dy <= 31) {
                moOut[0] = mo;
                dayOut[0] = dy;
                return true;
            }
        } catch (NumberFormatException ignored) {
            return false;
        }
        return false;
    }

    /**
     * 周/月表头模糊匹配：精确 → 去空白/统一分隔符 → 月日区间（忽略年份）→ 双向包含。
     * 供输出周列对齐到料计划/RD 等源表周列。
     */
    public static boolean weekHeadersMatch(String a, String b) {
        String na = BottleneckExcelUtils.normHdr(normalizeOutputWeekHdrText(a));
        String nb = BottleneckExcelUtils.normHdr(normalizeOutputWeekHdrText(b));
        if (na.isEmpty() || nb.isEmpty()) {
            return false;
        }
        if (na.equalsIgnoreCase(nb)) {
            return true;
        }
        String ca = compactWeekHdr(na);
        String cb = compactWeekHdr(nb);
        if (ca.equalsIgnoreCase(cb)) {
            return true;
        }
        int[] rangeA = monthDayRangeKey(na);
        int[] rangeB = monthDayRangeKey(nb);
        if (rangeA != null && rangeB != null
                && rangeA[0] == rangeB[0] && rangeA[1] == rangeB[1]
                && rangeA[2] == rangeB[2] && rangeA[3] == rangeB[3]) {
            return true;
        }
        String ua = ca.toUpperCase(Locale.ROOT);
        String ub = cb.toUpperCase(Locale.ROOT);
        return ua.contains(ub) || ub.contains(ua);
    }

    /** 拆月成周专用：Abb/中文/整月；不认 M/D/Y 单日期，也不认带 ~ 的周区间 */
    public static boolean isStrictMonthHeaderText(String hdr) {
        String norm = normalizeOutputWeekHdrText(hdr);
        if (norm.isEmpty() || weekHdrSeparatorPos(norm) > 0) {
            return false;
        }
        if (isChineseMonthHdrText(norm) || isAbbMonthHdrText(norm)) {
            return true;
        }
        int[] yr = {0};
        int[] mo = {0};
        return parseMonthHdrParts(norm, yr, mo);
    }

    /** ym2 是否为 ym1 的下一自然月（含 12 月 → 次年 1 月） */
    public static boolean isConsecutiveCalendarMonth(int[] ym1, int[] ym2) {
        if (ym1 == null || ym2 == null || ym1.length < 2 || ym2.length < 2) {
            return false;
        }
        int y1 = ym1[0];
        int m1 = ym1[1];
        int y2 = ym2[0];
        int m2 = ym2[1];
        if (y1 == y2 && m2 == m1 + 1) {
            return true;
        }
        return m1 == 12 && m2 == 1 && y2 == y1 + 1;
    }

    /** 月表头（非周区间）：Jan-26 / 2026/8/1 / 2026年8月 */
    public static boolean isMonthHeaderText(String hdr) {
        String norm = normalizeOutputWeekHdrText(hdr);
        if (norm.isEmpty() || weekHdrSeparatorPos(norm) > 0) {
            return false;
        }
        int[] yr = {0};
        int[] mo = {0};
        if (parseMonthHdrParts(norm, yr, mo)) {
            return true;
        }
        return isChineseMonthHdrText(norm) || isAbbMonthHdrText(norm) || isYmdMonthHdrText(norm);
    }

    /** @return [year, month]；无法解析返回 null */
    public static int[] parseYearMonth(String hdr) {
        String norm = normalizeOutputWeekHdrText(hdr);
        int[] yr = {0};
        int[] mo = {0};
        if (parseMonthHdrParts(norm, yr, mo)) {
            return new int[]{yr[0], mo[0]};
        }
        return null;
    }

    /** 一个月拆成四周表头，如 8/1`8/7 … 8/22`8/31（末周至月末） */
    public static String[] fourWeekRangeHeaders(int year, int month) {
        int lastDay = lastDayOfMonth(year, month);
        return new String[]{
                month + "/1`" + month + "/7",
                month + "/8`" + month + "/14",
                month + "/15`" + month + "/21",
                month + "/22`" + month + "/" + lastDay
        };
    }

    /** @deprecated 缺年份时按非闰年 2 月处理；优先使用 {@link #fourWeekRangeHeaders(int, int)} */
    public static String[] fourWeekRangeHeaders(int month) {
        return fourWeekRangeHeaders(2026, month);
    }

    private static int lastDayOfMonth(int year, int month) {
        switch (month) {
            case 2:
                return (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) ? 29 : 28;
            case 4:
            case 6:
            case 9:
            case 11:
                return 30;
            default:
                return 31;
        }
    }

    private static String compactWeekHdr(String hdr) {
        if (hdr == null) {
            return "";
        }
        String s = hdr.replace(" ", "").replace("\u00A0", "");
        s = s.replace('～', '~').replace('–', '~').replace('—', '~').replace('`', '~').replace('-', '~');
        // 去掉年份前缀便于 2025/03/03~… 与 3/3~… 再走区间比较前的压缩相等
        return s;
    }

    /** @return [m1,d1,m2,d2] 周区间；月头则 [m,0,m,0]；无法解析返回 null */
    private static int[] monthDayRangeKey(String hdr) {
        String h = BottleneckExcelUtils.normHdr(hdr);
        if (h.isEmpty()) {
            return null;
        }
        int p = weekHdrSeparatorPos(h);
        if (p > 0) {
            String a = h.substring(0, p - 1).trim();
            String b = h.substring(p).trim();
            int[] ma = {0};
            int[] da = {0};
            int[] mb = {0};
            int[] db = {0};
            if (!parseMonthDayPair(a, ma, da) || !parseMonthDayPair(b, mb, db)) {
                return null;
            }
            return new int[]{ma[0], da[0], mb[0], db[0]};
        }
        int[] yr = {0};
        int[] mo = {0};
        if (parseMonthHdrParts(h, yr, mo)) {
            return new int[]{mo[0], 0, mo[0], 0};
        }
        return null;
    }

}


