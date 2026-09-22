package com.pva.bottleneck;

/** 各源表数据末行（含表头下的数据区）。 */
public final class BnExportBounds {

    public final int bomEnd;
    public final int matEnd;
    public final int rdEnd;
    public final int stkEnd;
    public final int arrEnd;
    public final int planEnd;

    public BnExportBounds(int bomEnd, int matEnd, int rdEnd, int stkEnd, int arrEnd, int planEnd) {
        this.bomEnd = Math.max(bomEnd, 1);
        this.matEnd = Math.max(matEnd, 1);
        this.rdEnd = Math.max(rdEnd, 1);
        this.stkEnd = Math.max(stkEnd, 1);
        this.arrEnd = Math.max(arrEnd, 1);
        this.planEnd = Math.max(planEnd, 1);
    }
}
