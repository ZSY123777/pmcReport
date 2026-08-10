package com.poi.bottleneck.integrate;

/**
 * 周/月表头天数与类型判断的纯 Excel 公式片段，对齐 VBA {@code Expr*} 系列
 *（{@code ExprPeriodSpanDays} / {@code ExprLooksLikePeriodHdr} 等），
 * 不使用 {@code BottleneckPeriodSpanDays} 等 VBA UDF。
 */
public final class BottleneckWeekHdrExpr {

    private static final String CH_YEAR = "年";
    private static final String CH_MONTH = "月";

    private BottleneckWeekHdrExpr() {
    }

    /** 对齐 VBA {@code ExprPeriodSpanDays} */
    public static String periodSpanDays(String hdrAddr) {
        return "IF(" + hasWeekRangeSep(hdrAddr) + "," + weekSpanDateValue(hdrAddr)
                + ",IF(" + looksLikeMonthHdr(hdrAddr) + "," + monthSpanDays(hdrAddr)
                + ",IF(" + looksLikeChineseMonthHdr(hdrAddr) + "," + chineseMonthSpanDays(hdrAddr)
                + ",IF(" + looksLikeWeekHdr(hdrAddr) + "," + weekSpanDateValue(hdrAddr) + ",0))))";
    }

    /**
     * 天数行 LET 内 {@code d} 的紧凑表达式：覆盖周区间（{@code `/`~`/`}、{@code `}、{@code -}）与英文月表头，
     * 不用 {@code TEXTAFTER}/{@code TEXTBEFORE}（旧版 Excel 会 {@code #NAME?}），且总长须 &lt; 8192。
     */
    public static String periodSpanDaysCompact(String hdrVar) {
        String t = "SUBSTITUTE(SUBSTITUTE(SUBSTITUTE(TRIM(" + hdrVar + "),\"~\",\"|\"),\"`\",\"|\"),\"～\",\"|\")";
        String sepPipe = "FIND(\"|\"," + t + ")";
        String sepHyph = "IF(ISNUMBER(SEARCH(\"/\"," + t + ")),FIND(\"-\"," + t + "),0)";
        String sep = "IF(ISERROR(" + sepPipe + ")," + sepHyph + "," + sepPipe + ")";
        String left = "LEFT(" + t + "," + sep + "-1)";
        String right = "MID(" + t + "," + sep + "+1,99)";
        String weekDays = "IF(OR(" + sep + "<2,ISERROR(DATEVALUE(" + left + ")),ISERROR(DATEVALUE(" + right + "))),0,"
                + "DATEVALUE(" + right + ")-DATEVALUE(" + left + ")+1)";
        String monthDays = "SWITCH(LEFT(LOWER(TRIM(" + hdrVar + ")),3),"
                + "\"jan\",31,\"feb\",28,\"mar\",31,\"apr\",30,\"may\",31,\"jun\",30,"
                + "\"jul\",31,\"aug\",31,\"sep\",30,\"oct\",31,\"nov\",30,\"dec\",31,0)";
        return "IF(" + weekDays + ">0," + weekDays + "," + monthDays + ")";
    }

    /** 对齐 VBA {@code ExprLooksLikePeriodHdr} */
    public static String looksLikePeriodHdr(String hdrAddr) {
        return "OR(" + looksLikeWeekHdr(hdrAddr) + "," + looksLikeMonthHdr(hdrAddr)
                + "," + looksLikeChineseMonthHdr(hdrAddr) + ")";
    }

    private static String hdrTrimText(String hdrAddr) {
        String m = "LOWER(TEXT(" + hdrAddr + ",\"mmm\"))";
        return "IF(AND(ISNUMBER(" + hdrAddr + ")," + hdrAddr + ">20000," + hdrAddr + "<80000),"
                + "UPPER(LEFT(" + m + ",1))&MID(" + m + ",2,99)&\"-\"&TEXT(" + hdrAddr + ",\"yy\"),TRIM(" + hdrAddr + "))";
    }

    private static String looksLikeWeekHdr(String hdrAddr) {
        String t = hdrTrimText(hdrAddr);
        return "AND(LEN(" + t + ")>0,OR(ISNUMBER(SEARCH(\"/\"," + t + ")),ISNUMBER(SEARCH(\"`\"," + t + ")),"
                + "ISNUMBER(SEARCH(\"~\"," + t + "))))";
    }

    private static String hasWeekRangeSep(String hdrAddr) {
        String t = hdrTrimText(hdrAddr);
        return "OR(ISNUMBER(SEARCH(\"`\"," + t + ")),ISNUMBER(SEARCH(\"~\"," + t + ")),"
                + "ISNUMBER(SEARCH(\"|\"," + t + ")),ISNUMBER(SEARCH(\"～\"," + t + ")))";
    }

    private static String looksLikeAbbMonthHdr(String hdrAddr) {
        String t = "LOWER(TRIM(" + hdrAddr + "))";
        return "AND(LEN(" + t + ")>=6,NOT(" + hasWeekRangeSep(hdrAddr) + "),ISNUMBER(SEARCH(\"-\"," + t + ")),"
                + "LEN(" + t + ")-LEN(SUBSTITUTE(" + t + ",\"-\",\"\"))=1,NOT(ISNUMBER(SEARCH(\"/\"," + t + "))))";
    }

    private static String looksLikeLegacyYmdMonthHdr(String hdrAddr) {
        String t = hdrTrimText(hdrAddr);
        String p1 = "FIND(\"/\"," + t + ")";
        String yr = "LEFT(" + t + "," + p1 + "-1)";
        return "AND(LEN(" + t + ")>0,NOT(" + hasWeekRangeSep(hdrAddr) + "),NOT(" + looksLikeChineseMonthHdr(hdrAddr) + "),"
                + "LEN(" + t + ")-LEN(SUBSTITUTE(" + t + ",\"/\",\"\"))=2,"
                + "OR(--" + yr + ">=100,AND(LEN(" + yr + ")>=2,--" + yr + ">=20)))";
    }

    private static String looksLikeMonthHdr(String hdrAddr) {
        return "OR(" + looksLikeAbbMonthHdr(hdrAddr) + "," + looksLikeLegacyYmdMonthHdr(hdrAddr) + ")";
    }

    private static String looksLikeChineseMonthHdr(String hdrAddr) {
        String t = "TRIM(" + hdrAddr + ")";
        return "AND(LEN(" + t + ")>0,NOT(" + hasWeekRangeSep(hdrAddr) + "),"
                + "ISNUMBER(SEARCH(\"" + CH_YEAR + "\"," + t + ")),ISNUMBER(SEARCH(\"" + CH_MONTH + "\"," + t + ")))";
    }

    private static String chineseMonthHdrToDate(String hdrAddr) {
        String t = "SUBSTITUTE(SUBSTITUTE(TRIM(" + hdrAddr + "),\"-\",\"\"),\" \",\"\")";
        String pY = "FIND(\"" + CH_YEAR + "\"," + t + ")";
        String pM = "FIND(\"" + CH_MONTH + "\"," + t + ")";
        String yr = "IF(--LEFT(" + t + "," + pY + "-1)<100,2000+--LEFT(" + t + "," + pY + "-1),--LEFT(" + t + "," + pY + "-1))";
        return "DATE(" + yr + ",--MID(" + t + "," + pY + "+1," + pM + "-" + pY + "-1),1)";
    }

    private static String chineseMonthSpanDays(String hdrAddr) {
        String d = chineseMonthHdrToDate(hdrAddr);
        return "IF(ISERROR(" + d + "),0,DAY(EOMONTH(" + d + ",0)))";
    }

    private static String normWeekHdrSep(String hdrAddr) {
        return "SUBSTITUTE(SUBSTITUTE(SUBSTITUTE(TRIM(" + hdrAddr + "),\"~\",\"|\"),\"`\",\"|\"),\"～\",\"|\")";
    }

    private static String weekSpanDateValue(String hdrAddr) {
        String t = normWeekHdrSep(hdrTrimText(hdrAddr));
        String sep = "FIND(\"|\"," + t + ")";
        return "IF(ISERROR(" + sep + "),0,IF(OR(ISERROR(DATEVALUE(LEFT(" + t + "," + sep + "-1))),"
                + "ISERROR(DATEVALUE(MID(" + t + "," + sep + "+1,99)))),0,"
                + "DATEVALUE(MID(" + t + "," + sep + "+1,99))-DATEVALUE(LEFT(" + t + "," + sep + "-1))+1))";
    }

    private static String abbMonthHdrToDate(String hdrAddr) {
        String t = "LOWER(TRIM(" + hdrAddr + "))";
        return "DATE(2000+--RIGHT(" + t + ",2),SWITCH(LEFT(" + t + ",3),"
                + "\"jan\",1,\"feb\",2,\"mar\",3,\"apr\",4,\"may\",5,\"jun\",6,"
                + "\"jul\",7,\"aug\",8,\"sep\",9,\"oct\",10,\"nov\",11,\"dec\",12,1),1)";
    }

    private static String legacyYmdMonthHdrToDate(String hdrAddr) {
        String t = hdrTrimText(hdrAddr);
        String p1 = "FIND(\"/\"," + t + ")";
        String p2 = "FIND(\"/\"," + t + "," + p1 + "+1)";
        String yr = "IF(--LEFT(" + t + "," + p1 + "-1)<100,2000+--LEFT(" + t + "," + p1 + "-1),--LEFT(" + t + "," + p1 + "-1))";
        return "DATE(" + yr + ",--MID(" + t + "," + p1 + "+1," + p2 + "-" + p1 + "-1),--MID(" + t + "," + p2 + "+1,99))";
    }

    private static String monthHdrToDate(String hdrAddr) {
        return "IF(" + looksLikeAbbMonthHdr(hdrAddr) + "," + abbMonthHdrToDate(hdrAddr)
                + "," + legacyYmdMonthHdrToDate(hdrAddr) + ")";
    }

    private static String monthSpanDays(String hdrAddr) {
        String d = monthHdrToDate(hdrAddr);
        return "IF(ISERROR(" + d + "),0,DAY(EOMONTH(" + d + ",0)))";
    }
}
