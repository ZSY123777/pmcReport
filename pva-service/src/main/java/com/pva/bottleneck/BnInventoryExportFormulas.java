package com.pva.bottleneck;

/**
 * 库存数据 Sheet：线边/地点/OPO汇总/辅助列写 Excel 公式（与标准瓶颈表一致）。
 */
final class BnInventoryExportFormulas {

    static final int COL_PLANT = 1;
    static final int COL_PN = 2;
    static final int COL_STORAGE = 6;
    static final int COL_PR_PO = 13;
    static final int COL_PO_EXEC = 15;
    static final int COL_LINE_SIDE = 20;
    static final int COL_SITE = 21;
    static final int COL_OPO = 22;
    static final int COL_AUX = 23;

    private BnInventoryExportFormulas() {
    }

    static String auxKey(int row) {
        return BnExcelRef.addr(COL_PLANT, row) + "&" + BnExcelRef.addr(COL_STORAGE, row);
    }

    static String lineSide(int row) {
        return "IFERROR(VLOOKUP(" + auxLookupKey(row) + "," + locationTable() + ",2,0),\"\")";
    }

    static String site(int row) {
        return "IFERROR(VLOOKUP(" + auxLookupKey(row) + "," + locationTable() + ",3,0),\"\")";
    }

    /** 列锁定、行相对，与 {@code $W2} 一致，避免整列绝对引用拖慢填充。 */
    private static String auxLookupKey(int row) {
        return BnExcelRef.addrAbsCol(BnInventoryExportFormulas.COL_AUX, row);
    }

    private static String locationTable() {
        return BnExcelRef.sheet(BnSheetNames.LOCATION_OWNER) + "!$D:$F";
    }

    static String opoTotal(int row) {
        return BnExcelRef.addr(COL_PO_EXEC, row) + "+" + BnExcelRef.addr(COL_PR_PO, row);
    }
}
