package com.pva.bottleneck;

/**
 * 9 张原始表列号（与 {@link BnSheetLayout} 导出布局一致，1-based）。
 */
public final class BnSourceCols {

    public static final int PLAN_DATA_START = BnSheetLayout.ProdPlan.DATA_START_ROW;
    public static final int PLAN_MODEL = BnSheetLayout.ProdPlan.COL_MODEL;
    public static final int PLAN_PROC = BnSheetLayout.ProdPlan.COL_PROCESS;
    public static final int PLAN_FACTORY = BnSheetLayout.ProdPlan.COL_FACTORY;
    public static final int PLAN_WEEK_START = BnSheetLayout.ProdPlan.FIRST_PERIOD_COL;

    public static final int BOM_DATA_START = BnSheetLayout.BomList.DATA_START_ROW;
    public static final int BOM_MODEL = 1;
    public static final int BOM_PROC = 3;
    public static final int BOM_PN = 7;
    /** BOM 清单 Rev.（版本）列。 */
    public static final int BOM_REV = 8;
    /** BOM 清单 Part Type 列。 */
    public static final int BOM_PART_TYPE = 10;
    public static final int BOM_DESC = 11;
    public static final int BOM_QTY = 12;
    public static final int BOM_SCRAP = 13;
    public static final int BOM_SUPP = 14;
    /** BOM 清单 AlternateGroup（表头第 16 列）。 */
    public static final int BOM_ALT_GROUP = 16;
    /** BOM 清单 Priority（表头第 17 列）：1 = 组内主料，≥2 = 替代料。 */
    public static final int BOM_PRIORITY = 17;
    public static final int BOM_IS_DO = 21;

    public static final int MAT_DATA_START = BnSheetLayout.MaterialMaster.DATA_START_ROW;
    public static final int MAT_PN = BnSheetLayout.MaterialMaster.FIRST_COL + 1;
    public static final int MAT_DESC = BnSheetLayout.MaterialMaster.FIRST_COL + 3;
    public static final int MAT_BUY = BnSheetLayout.MaterialMaster.FIRST_COL + 4;
    public static final int MAT_MFG = BnSheetLayout.MaterialMaster.FIRST_COL + 6;
    /** 最小包装量（物料主数据第 11 列；「最小起订量」为前一列，尾部指标取包装量）。 */
    public static final int MAT_MIN_PACK = BnSheetLayout.MaterialMaster.FIRST_COL + 10;
    public static final int MAT_DELIVERY = BnSheetLayout.MaterialMaster.FIRST_COL + 11;
    public static final int MAT_RECEIPT = BnSheetLayout.MaterialMaster.FIRST_COL + 12;
    public static final int MAT_CATEGORY = BnSheetLayout.MaterialMaster.FIRST_COL + 16;
    public static final int MAT_SCRAP = BnSheetLayout.MaterialMaster.FIRST_COL + 18;

    public static final int RD_DATA_START = BnSheetLayout.RdDemand.DATA_START_ROW;
    public static final int RD_MODEL = BnSheetLayout.RdDemand.FIRST_FIXED_COL;
    public static final int RD_PROC = BnSheetLayout.RdDemand.FIRST_FIXED_COL + 2;
    public static final int RD_PN = BnSheetLayout.RdDemand.COL_BOM_MATERIAL;
    public static final int RD_PART_TYPE = BnSheetLayout.RdDemand.FIRST_FIXED_COL + 9;
    public static final int RD_DESC = BnSheetLayout.RdDemand.FIRST_FIXED_COL + 10;
    public static final int RD_PARENT = BnSheetLayout.RdDemand.FIRST_FIXED_COL + 5;
    /** 报废率（RD 总需求固定列，与表头「报废率」一致）。 */
    public static final int RD_SCRAP = BnSheetLayout.RdDemand.FIRST_FIXED_COL + 12;
    public static final int RD_WEEK_START = BnSheetLayout.RdDemand.FIRST_PERIOD_COL;

    public static final int STK_DATA_START = BnSheetLayout.Inventory.DATA_START_ROW;
    public static final int STK_FACTORY = 1;
    public static final int STK_PN = 2;
    public static final int STK_QTY = 9;
    public static final int STK_PR_PO = 13;
    public static final int STK_RD_OPR = 14;
    public static final int STK_PO_EXEC = 15;
    public static final int STK_LINE_SIDE = 20;
    public static final int STK_SITE = 21;
    /** 库存数据「OPO汇总」列（{@link BnSheetHeaders#INVENTORY} 第 22 列）。 */
    public static final int STK_OPO = 22;
    public static final int STK_AUX = 23;

    public static final int ARR_DATA_START = BnSheetLayout.ArrivalPlan.DATA_START_ROW;
    public static final int ARR_PN = BnSheetLayout.ArrivalPlan.COL_MATERIAL;
    public static final int ARR_WEEK_START = BnSheetLayout.ArrivalPlan.FIRST_PERIOD_COL;

    private BnSourceCols() {
    }
}
