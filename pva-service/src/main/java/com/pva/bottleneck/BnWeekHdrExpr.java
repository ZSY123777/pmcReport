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

    /** 周区间表头归一化（` / ~ / 全角连字符），与 {@link BnPeriodUtil#rangeLabelsMatch} 对齐。 */
    static String normalizeWeekHdrCell(String cellRef) {
        return "TRIM(SUBSTITUTE(SUBSTITUTE(SUBSTITUTE(" + cellRef + ",\"~\",CHAR(96)),\"－\",\"-\"),\"—\",\"-\"))";
    }

    static String normalizeWeekHdrRange(String rangeRef) {
        return "TRIM(SUBSTITUTE(SUBSTITUTE(SUBSTITUTE(" + rangeRef + ",\"~\",CHAR(96)),\"－\",\"-\"),\"—\",\"-\"))";
    }

    /**
     * 输出周列表头 → 到料/RD 周期列序号：精确 → 归一化周区间；月份格仅用精确或 mmm-yy（不对周列用 mmm-yy，避免同月多周错位）。
     */
    static String periodColIndexMatch(String hdrAddr, String periodHdrRange) {
        String exact = "MATCH(" + hdrAddr + "," + periodHdrRange + ",0)";
        String normCell = normalizeWeekHdrCell(hdrAddr);
        String normRange = normalizeWeekHdrRange(periodHdrRange);
        String norm = "MATCH(1,INDEX(-(-(" + normRange + "=" + normCell + ")),0),0)";
        String month = "IFERROR(" + exact + ",IFERROR(MATCH(TEXT(" + hdrAddr + ",\"mmm-yy\"),"
                + "TEXT(" + periodHdrRange + ",\"mmm-yy\"),0),0))";
        return "IF(ISNUMBER(" + hdrAddr + ")," + month + ",IFERROR(" + exact + ",IFERROR(" + norm + ",0)))";
    }
}
