package com.pva.bottleneck;

/**
 * 瓶颈明细标准模板版式（来源：20260906 瓶颈表）。
 * 导入/导出共用同一套行列定义；导出在内置模板上只回填数据区。
 */
public final class BnSheetLayout {

    private BnSheetLayout() {
    }

    public static final class AltGroup {
        public static final int DATA_START_ROW = 2;
        public static final int LAST_COL = 5;
    }

    public static final class ProdPlan {
        public static final int HEADER_ROW = 4;
        public static final int DATA_START_ROW = 5;
        /** 对齐瓶颈明细导出模板：A 项目辅助、B 备注、C Sheet 名称、D 生产工厂、E 机种、F 制程端、G+ 周期 */
        public static final int COL_PROJECT_AUX = 1;
        public static final int COL_REMARK = 2;
        public static final int COL_SHEET_TITLE = 3;
        public static final int COL_FACTORY = 4;
        public static final int COL_MODEL = 5;
        public static final int COL_PROCESS = 6;
        public static final int FIRST_PERIOD_COL = 7;
        public static final int MAX_PERIOD_COL = 80;
    }

    public static final class BomList {
        public static final int HEADER_ROW = 4;
        public static final int DATA_START_ROW = 5;
        public static final int LAST_COL = 21;
    }

    public static final class MaterialMaster {
        public static final int DATA_START_ROW = 2;
        public static final int FIRST_COL = 2;
        public static final int LAST_COL = 24;
    }

    public static final class RdDemand {
        public static final int HEADER_ROW = 2;
        public static final int DATA_START_ROW = 3;
        public static final int COL_BOM_MATERIAL = 8;
        public static final int FIRST_FIXED_COL = 2;
        public static final int LAST_FIXED_COL = 20;
        public static final int COL_SIX_MONTH = 21;
        public static final int COL_TOTAL_DEMAND = 22;
        public static final int FIRST_PERIOD_COL = 23;
        public static final int MAX_PERIOD_COL = 120;
    }

    public static final class Inventory {
        public static final int DATA_START_ROW = 2;
        public static final int LAST_COL = 23;
    }

    public static final class InventoryBlock {
        public static final int DATA_START_ROW = 2;
        public static final int LAST_COL = 19;
    }

    public static final class ArrivalPlan {
        public static final int HEADER_ROW = 1;
        public static final int DATA_START_ROW = 2;
        public static final int COL_MATERIAL = 1;
        public static final int FIRST_PERIOD_COL = 2;
        public static final int MAX_PERIOD_COL = 80;
    }

    public static final class LocationOwner {
        public static final int DATA_START_ROW = 2;
        public static final int LAST_COL = 6;
    }
}
