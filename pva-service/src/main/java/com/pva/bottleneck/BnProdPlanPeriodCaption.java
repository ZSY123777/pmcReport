package com.pva.bottleneck;

/** 投产计划表第 2/3 行周期列表头（存于 BN_ProdPlan 同列冗余）。 */
public final class BnProdPlanPeriodCaption {

    public static final BnProdPlanPeriodCaption EMPTY = new BnProdPlanPeriodCaption("", "");

    public final String row2;
    public final String row3;

    public BnProdPlanPeriodCaption(String row2, String row3) {
        this.row2 = row2 == null ? "" : row2.trim();
        this.row3 = row3 == null ? "" : row3.trim();
    }
}
