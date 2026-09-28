package com.pva.bottleneck;

/** 投产计划表第 1/2/3 行周期列表头（存于 BN_ProdPlan 同列冗余）。 */
public final class BnProdPlanPeriodCaption {

    public static final BnProdPlanPeriodCaption EMPTY = new BnProdPlanPeriodCaption("", "", "");

    /** 第 1 行：瓶颈分配-物料 / 光学投产-DP（匹配需求汇总 PeriodGroup）。 */
    public final String row1;
    public final String row2;
    public final String row3;

    public BnProdPlanPeriodCaption(String row1, String row2, String row3) {
        this.row1 = row1 == null ? "" : row1.trim();
        this.row2 = row2 == null ? "" : row2.trim();
        this.row3 = row3 == null ? "" : row3.trim();
    }
}
