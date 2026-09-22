package com.pva.bottleneck;



/**

 * 周/月表头天数与类型判断的 Excel 公式片段（对齐 poi {@link com.poi.bottleneck.integrate.BottleneckWeekHdrExpr}）。

 */

final class BnWeekHdrExpr {



    private BnWeekHdrExpr() {

    }



    /**

     * 嵌套 LET 内按 TRIM(raw) 解析周区间/月表头天数（对齐用户模板公式）。

     * 变量：h, norm, sep, span；返回值表达式。

     */

    static String periodSpanDaysNestedLet() {

        String norm = "SUBSTITUTE(SUBSTITUTE(SUBSTITUTE(h,\"~\",\"|\"),\"`\",\"|\"),\"～\",\"|\")";

        String sep = "IF(ISERROR(FIND(\"|\",norm)),IF(ISNUMBER(SEARCH(\"/\",norm)),FIND(\"-\",norm),0),FIND(\"|\",norm))";

        String span = "IF(OR(sep<2,ISERROR(DATEVALUE(LEFT(norm,sep-1))),ISERROR(DATEVALUE(MID(norm,sep+1,99)))),0,"

                + "DATEVALUE(MID(norm,sep+1,99))-DATEVALUE(LEFT(norm,sep-1))+1)";

        String monthFallback = "IFERROR(DAY(EOMONTH(DATEVALUE(h),0)),"

                + "SWITCH(LEFT(LOWER(h),3),"

                + "\"jan\",31,\"feb\",28,\"mar\",31,\"apr\",30,\"may\",31,\"jun\",30,"

                + "\"jul\",31,\"aug\",31,\"sep\",30,\"oct\",31,\"nov\",30,\"dec\",31,0))";

        return "h,TRIM(raw),norm," + norm + ",sep," + sep + ",span," + span + ","

                + "IF(span>0,span," + monthFallback + ")";

    }

}


