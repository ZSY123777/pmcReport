package com.pva.bottleneck;

/** 周/月表头天数与类型判断的 Excel 公式片段（周区间仅 {@code `} / CHAR(96) 分隔）。 */
final class BnWeekHdrExpr {

    private BnWeekHdrExpr() {
    }

    /** 单层 LET 内变量：{@code h,sep,span}（{@code raw} 由外层 LET 提供）。 */
    static String periodSpanDaysFlatArgs() {
        String sep = "IFERROR(FIND(CHAR(96),h),0)";
        String span = "IF(OR(sep<2,ISERROR(DATEVALUE(LEFT(h,sep-1))),ISERROR(DATEVALUE(MID(h,sep+1,99)))),0,"
                + "DATEVALUE(MID(h,sep+1,99))-DATEVALUE(LEFT(h,sep-1))+1)";
        return "h,TRIM(raw),sep," + sep + ",span," + span;
    }

    static String monthDaysFallback() {
        return "IFERROR(DAY(EOMONTH(DATEVALUE(h),0)),"
                + "SWITCH(LEFT(LOWER(h),3),"
                + "\"jan\",31,\"feb\",28,\"mar\",31,\"apr\",30,\"may\",31,\"jun\",30,"
                + "\"jul\",31,\"aug\",31,\"sep\",30,\"oct\",31,\"nov\",30,\"dec\",31,0))";
    }
}
