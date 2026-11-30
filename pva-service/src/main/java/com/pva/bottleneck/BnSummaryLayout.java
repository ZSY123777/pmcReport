package com.pva.bottleneck;



/**

 * 瓶颈汇总 Sheet 版式（对齐导入模板「瓶颈汇总格式」）。

 */

public final class BnSummaryLayout {



    /** 全量料号块明细（分配前/后）。 */
    public static final String SHEET = BnOutLayout.DEMAND_DETAIL_SHEET;
    /** 风险料号子集。 */
    public static final String SHEET_RISK = BnOutLayout.SUMMARY_SHEET;



    public static final int ROW_RISK_LEGEND_START = 1;

    /** 需求汇总右上角图例下：机种列固定说明（与模板 N6 一致）。 */
    public static final int ROW_DEMAND_SCOPE_LABEL = 6;

    public static final String DEMAND_SCOPE_LABEL = "瓶颈机种所有物料";

    /** 周列风险类型辅助行（1/2/3），与 {@link BnRiskFormulaLogic} 一致。 */
    public static final int ROW_RISK_KIND = 5;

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

    public static final String TOTAL_GAP = "投产缺口";

    public static final String ORDER_GAP = "订单缺口";

    /** 备注公式暂未算出值时的底色兜底（与「高风险预警」同色）。 */
    static final String RISK_HIGH_FALLBACK = "高风险预警";



    private BnSummaryLayout() {

    }



    /**

     * @param pnHeaderRows 兼容参数，已忽略（溢出替代料改占用总需求等汇总行，不增加块高）

     */

    public static int blockSize(int modelCount, int pnHeaderRows) {
        return blockSize(modelCount, 0, pnHeaderRows);
    }

    /** @param planCount 投产计划机种数；{@code otherDetailCount} 为需求汇总中非计划机种数（&gt;0 时多 2 行「其他机种」汇总）。 */
    public static int blockSize(int planCount, int otherDetailCount, int pnHeaderRows) {
        return modelSectionRows(planCount, otherDetailCount) + 7;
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
        return blockFirst + planCount * 2;
    }

    /** 其他机种汇总行（分配前），位于全部其他机种明细之后，便于总需求 SUM 引用。 */
    public static int otherSummaryBeforeRow(int blockFirst, int pnHeaderRows, int planCount, int otherDetailCount) {
        return otherDetailStartRow(blockFirst, pnHeaderRows, planCount, otherDetailCount) + otherDetailCount * 2;
    }

    public static int aggregateStartRow(int blockFirst, int pnHeaderRows, int planCount, int otherDetailCount) {
        return blockFirst + modelSectionRows(planCount, otherDetailCount);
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
            return blockFirst;
        }
        return modelStartRow(blockFirst, pnHeaderRows, planCount - 1) + 1;
    }

    public static int modelStartRow(int blockFirst, int pnHeaderRows, int modelIndex) {
        return blockFirst + modelIndex * 2;
    }



    public static int modelEndRow(int blockFirst, int pnHeaderRows, int modelCount) {
        return modelEndRow(blockFirst, pnHeaderRows, modelCount, 0);
    }

    public static int modelEndRow(int blockFirst, int pnHeaderRows, int planCount, int otherDetailCount) {
        int logical = logicalModelCount(planCount, otherDetailCount);
        if (logical <= 0) {
            return blockFirst;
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

    /** 块内可写各替代料 I~K 的行数：投产机种分配前/后 + 其他机种汇总（不含折叠内的其他机种明细）。 */
    public static int altInventorySlotCount(int planCount, int otherDetailCount) {
        int n = Math.max(0, planCount) * 2;
        if (otherDetailCount > 0) {
            n += 2;
        }
        return n;
    }

    /** 替代料数超过机种行容量时，需占用汇总行（总需求/到料/缺口等）写 D 列料号+库存的颗数。 */
    public static int altExtraPnHeaderRows(int altMemberCount, int planCount, int otherDetailCount) {
        if (altMemberCount <= 1) {
            return 0;
        }
        return Math.max(0, altMemberCount - altInventorySlotCount(planCount, otherDetailCount));
    }

    /** 溢出替代料占用行：总需求前/后 → 到料 → 总缺口 → 订单缺口（不新增块内行）。 */
    public static java.util.List<Integer> altOverflowAggregateRowSlots(int blockFirst, int overflowCount,
                                                                      int planCount, int otherDetailCount) {
        java.util.List<Integer> pool = new java.util.ArrayList<>(7);
        pool.add(totalDemandBeforeRow(blockFirst, 0, planCount, otherDetailCount));
        pool.add(totalDemandAfterRow(blockFirst, 0, planCount, otherDetailCount));
        pool.add(arrivalRow(blockFirst, 0, planCount, otherDetailCount));
        pool.add(totalGapBeforeRow(blockFirst, 0, planCount, otherDetailCount));
        pool.add(totalGapAfterRow(blockFirst, 0, planCount, otherDetailCount));
        pool.add(orderGapBeforeRow(blockFirst, 0, planCount, otherDetailCount));
        pool.add(orderGapAfterRow(blockFirst, 0, planCount, otherDetailCount));
        int n = Math.min(Math.max(overflowCount, 0), pool.size());
        return pool.subList(0, n);
    }

    /** 大替代组各料号 I~K：机种/其他机种汇总行 + 放不下的占用 {@link #altOverflowAggregateRowSlots}。 */
    public static java.util.List<Integer> altInventoryRowSlots(int blockFirst, int pnHeaderRows, int planCount,
                                                                int otherDetailCount) {
        java.util.List<Integer> slots = new java.util.ArrayList<>();
        for (int i = 0; i < planCount; i++) {
            int before = modelStartRow(blockFirst, pnHeaderRows, i);
            slots.add(before);
            slots.add(before + 1);
        }
        if (otherDetailCount > 0) {
            int otherBefore = otherSummaryBeforeRow(blockFirst, pnHeaderRows, planCount, otherDetailCount);
            slots.add(otherBefore);
            slots.add(otherBefore + 1);
        }
        if (pnHeaderRows > 0) {
            slots.addAll(altOverflowAggregateRowSlots(blockFirst, pnHeaderRows, planCount, otherDetailCount));
        }
        return slots;
    }

    /**
     * 大替代组料号竖排目标行：首机种分配前/后、其他机种分配前/后、到料、总需求、总缺口、订单缺口…
     * 超过 2 颗料时 D 列用块首单元格换行竖排，库存仍写在对应 slot 行。
     */
    public static java.util.List<Integer> altPnRowSlots(int blockFirst, int planCount, int otherDetailCount) {
        return altPnRowSlots(blockFirst, 0, planCount, otherDetailCount);
    }

    public static java.util.List<Integer> altPnRowSlots(int blockFirst, int pnHeaderRows, int planCount,
                                                         int otherDetailCount) {
        java.util.List<Integer> slots = new java.util.ArrayList<>();
        if (planCount > 0) {
            int firstBefore = modelStartRow(blockFirst, pnHeaderRows, 0);
            slots.add(firstBefore);
            slots.add(firstBefore + 1);
        }
        if (otherDetailCount > 0) {
            int otherBefore = otherSummaryBeforeRow(blockFirst, pnHeaderRows, planCount, otherDetailCount);
            slots.add(otherBefore);
            slots.add(otherBefore + 1);
        }
        slots.add(arrivalRow(blockFirst, pnHeaderRows, planCount, otherDetailCount));
        int totalBefore = totalDemandBeforeRow(blockFirst, pnHeaderRows, planCount, otherDetailCount);
        slots.add(totalBefore);
        slots.add(totalBefore + 1);
        int gapBefore = totalGapBeforeRow(blockFirst, pnHeaderRows, planCount, otherDetailCount);
        slots.add(gapBefore);
        slots.add(gapBefore + 1);
        int ordBefore = orderGapBeforeRow(blockFirst, pnHeaderRows, planCount, otherDetailCount);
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


