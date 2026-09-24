package com.pva.bottleneck;

/** 分机种 Sheet 尾部列表头（对齐参考 xlsm / {@link BnTailFormulaBuilder}）。 */
public final class BnTailHeaders {

    public static final String GAP_DAYS = "缺料天数";
    public static final String MOQ = "最小包装量";
    public static final String PROJ_LT = "项目需求 L/T";
    public static final String TOTAL_LT = "总需求 L/T";
    public static final String PROJ_REPL = "项目补单核算";
    public static final String TOTAL_REPL = "总需求补单核算";
    public static final String REPLEN_QTY = "补单数量";
    public static final String STOCK_KIT = "库存齐套数量";
    public static final String LT_RATIO = "项目需求/总需求 L/T";
    public static final String ORDER_NOTE = "下单备注";

    private BnTailHeaders() {
    }
}
