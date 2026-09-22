package com.pva.bottleneck;



/**

 * 瓶颈汇总 Sheet 版式（对齐导入模板「瓶颈汇总格式」）。

 */

public final class BnSummaryLayout {



    public static final String SHEET = BnOutLayout.SUMMARY_SHEET;



    public static final int ROW_RISK_LEGEND_START = 1;

    public static final int ROW_DAYS = 6;

    public static final int ROW_HDR = 7;

    public static final int ROW_DATA_START = 8;



    public static final int COL_TYPE = 1;

    public static final int COL_BUY = 2;

    public static final int COL_PROC = 3;

    public static final int COL_PN = 4;

    public static final int COL_VER = 5;

    public static final int COL_DESC = 6;

    public static final int COL_SUPP = 7;

    public static final int COL_LT = 8;

    public static final int COL_STK = 9;

    public static final int COL_PRPO = 10;

    public static final int COL_PO = 11;

    public static final int COL_REMARK = 12;

    public static final int COL_MODEL_TYPE = 13;

    public static final int COL_MODEL = 14;

    public static final int COL_QTY = 15;

    public static final int COL_OVER = 16;

    public static final int COL_PARENT = 17;

    public static final int COL_PARENT_STK = 18;

    public static final int COL_ROW_TYPE = 19;

    public static final int COL_WEEK_START = 20;



    public static final String ALLOC_BEFORE = "分配前";

    public static final String ALLOC_AFTER = "分配后";

    public static final String TOTAL_DEMAND = "总需求";

    public static final String ARRIVAL_PREFIX = "到料计划-";

    public static final String TOTAL_GAP = "总缺口";

    public static final String ORDER_GAP = "订单缺口";



    private BnSummaryLayout() {

    }



    /**

     * @param pnHeaderRows 同替代组多料号时的额外表头行数（0=单料号与首行机种合并；&gt;1 时先占多行料号表头）

     */

    public static int blockSize(int modelCount, int pnHeaderRows) {
        return blockSize(modelCount, 0, pnHeaderRows);
    }

    /** @param planCount 投产计划机种数；{@code otherDetailCount} 为需求汇总中非计划机种数（&gt;0 时多 2 行「其他机种」汇总）。 */
    public static int blockSize(int planCount, int otherDetailCount, int pnHeaderRows) {
        int headers = pnHeaderRows > 0 ? pnHeaderRows : 0;
        return headers + modelSectionRows(planCount, otherDetailCount) + 7;
    }

    public static int modelSectionRows(int planCount, int otherDetailCount) {
        int planRows = Math.max(0, planCount) * 2;
        if (otherDetailCount <= 0) {
            return planRows;
        }
        return planRows + 2 + otherDetailCount * 2;
    }

    public static int logicalModelCount(int planCount, int otherDetailCount) {
        int logical = Math.max(0, planCount);
        if (otherDetailCount > 0) {
            logical++;
        }
        return logical;
    }

    /** 其他机种明细首行（分配前），位于投产计划机种行之后。 */
    public static int otherDetailStartRow(int blockFirst, int pnHeaderRows, int planCount, int otherDetailCount) {
        if (otherDetailCount <= 0) {
            throw new IllegalArgumentException("otherDetailCount must be > 0");
        }
        return blockFirst + pnHeaderRows + planCount * 2;
    }

    /** 其他机种汇总行（分配前），位于全部其他机种明细之后，便于总需求 SUM 引用。 */
    public static int otherSummaryBeforeRow(int blockFirst, int pnHeaderRows, int planCount, int otherDetailCount) {
        return otherDetailStartRow(blockFirst, pnHeaderRows, planCount, otherDetailCount) + otherDetailCount * 2;
    }

    public static int aggregateStartRow(int blockFirst, int pnHeaderRows, int planCount, int otherDetailCount) {
        return blockFirst + pnHeaderRows + modelSectionRows(planCount, otherDetailCount);
    }

    /**
     * 总需求 SUMPRODUCT 行区间上界：全部投产计划机种 + 其他机种明细，不含「其他机种」汇总行。
     */
    public static int totalDemandModelEndRow(int blockFirst, int pnHeaderRows, int planCount, int otherDetailCount) {
        if (otherDetailCount > 0) {
            return otherDetailStartRow(blockFirst, pnHeaderRows, planCount, otherDetailCount)
                    + otherDetailCount * 2 - 1;
        }
        if (planCount <= 0) {
            return blockFirst + pnHeaderRows;
        }
        return modelStartRow(blockFirst, pnHeaderRows, planCount - 1) + 1;
    }



    public static int modelStartRow(int blockFirst, int pnHeaderRows, int modelIndex) {

        if (pnHeaderRows > 0) {

            return blockFirst + pnHeaderRows + modelIndex * 2;

        }

        return blockFirst + modelIndex * 2;

    }



    public static int modelEndRow(int blockFirst, int pnHeaderRows, int modelCount) {
        return modelEndRow(blockFirst, pnHeaderRows, modelCount, 0);
    }

    public static int modelEndRow(int blockFirst, int pnHeaderRows, int planCount, int otherDetailCount) {
        int logical = logicalModelCount(planCount, otherDetailCount);
        if (logical <= 0) {
            return blockFirst + pnHeaderRows;
        }
        return logicalModelStartRow(blockFirst, pnHeaderRows, planCount, otherDetailCount, logical - 1) + 1;
    }

    public static int logicalModelStartRow(int blockFirst, int pnHeaderRows, int planCount,
                                           int otherDetailCount, int logicalIndex) {
        if (logicalIndex < planCount) {
            return modelStartRow(blockFirst, pnHeaderRows, logicalIndex);
        }
        if (otherDetailCount > 0 && logicalIndex == planCount) {
            return otherSummaryBeforeRow(blockFirst, pnHeaderRows, planCount, otherDetailCount);
        }
        throw new IllegalArgumentException("logicalIndex out of range: " + logicalIndex);
    }



    public static int firstAllocAfterRow(int blockFirst, int pnHeaderRows) {

        if (pnHeaderRows > 0) {

            return blockFirst + pnHeaderRows + 1;

        }

        return blockFirst + 1;

    }



    public static int totalDemandBeforeRow(int blockFirst, int pnHeaderRows, int modelCount) {
        return totalDemandBeforeRow(blockFirst, pnHeaderRows, modelCount, 0);
    }

    public static int totalDemandBeforeRow(int blockFirst, int pnHeaderRows, int planCount, int otherDetailCount) {
        return aggregateStartRow(blockFirst, pnHeaderRows, planCount, otherDetailCount);
    }



    public static int totalDemandAfterRow(int blockFirst, int pnHeaderRows, int modelCount) {
        return totalDemandAfterRow(blockFirst, pnHeaderRows, modelCount, 0);
    }

    public static int totalDemandAfterRow(int blockFirst, int pnHeaderRows, int planCount, int otherDetailCount) {
        return totalDemandBeforeRow(blockFirst, pnHeaderRows, planCount, otherDetailCount) + 1;
    }

    public static int arrivalRow(int blockFirst, int pnHeaderRows, int modelCount) {
        return arrivalRow(blockFirst, pnHeaderRows, modelCount, 0);
    }

    public static int arrivalRow(int blockFirst, int pnHeaderRows, int planCount, int otherDetailCount) {
        return totalDemandAfterRow(blockFirst, pnHeaderRows, planCount, otherDetailCount) + 1;
    }

    public static int totalGapBeforeRow(int blockFirst, int pnHeaderRows, int modelCount) {
        return totalGapBeforeRow(blockFirst, pnHeaderRows, modelCount, 0);
    }

    public static int totalGapBeforeRow(int blockFirst, int pnHeaderRows, int planCount, int otherDetailCount) {
        return arrivalRow(blockFirst, pnHeaderRows, planCount, otherDetailCount) + 1;
    }

    public static int totalGapAfterRow(int blockFirst, int pnHeaderRows, int modelCount) {
        return totalGapAfterRow(blockFirst, pnHeaderRows, modelCount, 0);
    }

    public static int totalGapAfterRow(int blockFirst, int pnHeaderRows, int planCount, int otherDetailCount) {
        return totalGapBeforeRow(blockFirst, pnHeaderRows, planCount, otherDetailCount) + 1;
    }

    public static int orderGapBeforeRow(int blockFirst, int pnHeaderRows, int modelCount) {
        return orderGapBeforeRow(blockFirst, pnHeaderRows, modelCount, 0);
    }

    public static int orderGapBeforeRow(int blockFirst, int pnHeaderRows, int planCount, int otherDetailCount) {
        return totalGapAfterRow(blockFirst, pnHeaderRows, planCount, otherDetailCount) + 1;
    }

    public static int orderGapAfterRow(int blockFirst, int pnHeaderRows, int modelCount) {
        return orderGapAfterRow(blockFirst, pnHeaderRows, modelCount, 0);
    }

    public static int orderGapAfterRow(int blockFirst, int pnHeaderRows, int planCount, int otherDetailCount) {
        return orderGapBeforeRow(blockFirst, pnHeaderRows, planCount, otherDetailCount) + 1;
    }

    /**
     * 大替代组料号竖排目标行：首机种分配前/后、其他机种分配前/后、到料、总需求、总缺口、订单缺口…
     * {@code pnHeaderRows} 恒为 0，料号写在块内业务行而非额外表头行。
     */
    public static java.util.List<Integer> altPnRowSlots(int blockFirst, int planCount, int otherDetailCount) {
        java.util.List<Integer> slots = new java.util.ArrayList<>();
        if (planCount > 0) {
            int firstBefore = modelStartRow(blockFirst, 0, 0);
            slots.add(firstBefore);
            slots.add(firstBefore + 1);
        }
        if (otherDetailCount > 0) {
            int otherBefore = otherSummaryBeforeRow(blockFirst, 0, planCount, otherDetailCount);
            slots.add(otherBefore);
            slots.add(otherBefore + 1);
        }
        slots.add(arrivalRow(blockFirst, 0, planCount, otherDetailCount));
        int totalBefore = totalDemandBeforeRow(blockFirst, 0, planCount, otherDetailCount);
        slots.add(totalBefore);
        slots.add(totalBefore + 1);
        int gapBefore = totalGapBeforeRow(blockFirst, 0, planCount, otherDetailCount);
        slots.add(gapBefore);
        slots.add(gapBefore + 1);
        int ordBefore = orderGapBeforeRow(blockFirst, 0, planCount, otherDetailCount);
        slots.add(ordBefore);
        slots.add(ordBefore + 1);
        return slots;
    }



    /** 兼容旧调用：单料号块。 */

    public static int blockSize(int modelCount) {

        return blockSize(modelCount, 0);

    }



    public static int modelStartRow(int blockFirst, int modelIndex) {

        return modelStartRow(blockFirst, 0, modelIndex);

    }



    public static int modelEndRow(int blockFirst, int modelCount) {

        return modelEndRow(blockFirst, 0, modelCount);

    }



    public static int totalDemandBeforeRow(int blockFirst, int modelCount) {

        return totalDemandBeforeRow(blockFirst, 0, modelCount);

    }



    public static int totalDemandAfterRow(int blockFirst, int modelCount) {

        return totalDemandAfterRow(blockFirst, 0, modelCount);

    }



    public static int arrivalRow(int blockFirst, int modelCount) {

        return arrivalRow(blockFirst, 0, modelCount);

    }



    public static int totalGapBeforeRow(int blockFirst, int modelCount) {

        return totalGapBeforeRow(blockFirst, 0, modelCount);

    }



    public static int totalGapAfterRow(int blockFirst, int modelCount) {

        return totalGapAfterRow(blockFirst, 0, modelCount);

    }



    public static int orderGapBeforeRow(int blockFirst, int modelCount) {

        return orderGapBeforeRow(blockFirst, 0, modelCount);

    }



    public static int orderGapAfterRow(int blockFirst, int modelCount) {

        return orderGapAfterRow(blockFirst, 0, modelCount);

    }

}


