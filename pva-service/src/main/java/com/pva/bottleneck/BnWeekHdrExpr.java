package com.pva.bottleneck;

/** 周/月表头天数与类型判断的 Excel 公式片段（周区间仅 {@code `} 分隔）。 */
final class BnWeekHdrExpr {

    private BnWeekHdrExpr() {
    }

    /** 嵌套 LET 内按 TRIM(raw) 解析周区间/月表头天数。 */
    static String periodSpanDaysNestedLet() {
        String sep = "IF(ISERROR(FIND(\"`\",h)),0,FIND(\"`\",h))";
        String span = "IF(OR(sep<2,ISERROR(DATEVALUE(LEFT(h,sep-1))),ISERROR(DATEVALUE(MID(h,sep+1,99)))),0,"
                + "DATEVALUE(MID(h,sep+1,99))-DATEVALUE(LEFT(h,sep-1))+1)";
        String monthFallback = "IFERROR(DAY(EOMONTH(DATEVALUE(h),0)),"
                + "SWITCH(LEFT(LOWER(h),3),"
                + "\"jan\",31,\"feb\",28,\"mar\",31,\"apr\",30,\"may\",31,\"jun\",30,"
                + "\"jul\",31,\"aug\",31,\"sep\",30,\"oct\",31,\"nov\",30,\"dec\",31,0))";
        return "h,TRIM(raw),sep," + sep + ",span," + span + ","
                + "IF(span>0,span," + monthFallback + ")";
    }
}
