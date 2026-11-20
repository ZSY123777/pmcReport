package com.pva.bottleneck;

    /**
     * 库存数据 Sheet：线边/地点/OPO汇总/辅助列。
     *
     * <p>查找区域必须<b>有界</b>：整列引用会让每次 VLOOKUP 扫 104 万行，
     * 库存表几万行乘 2 次查找直接把 Excel 卡死。</p>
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

    static String lineSide(int row, int locationEndRow) {
        return "IFERROR(VLOOKUP(" + auxLookupKey(row) + "," + locationTable(locationEndRow) + ",2,0),\"\")";
    }

    static String site(int row, int locationEndRow) {
        return "IFERROR(VLOOKUP(" + auxLookupKey(row) + "," + locationTable(locationEndRow) + ",3,0),\"\")";
    }

    /** 列锁定、行相对，与 {@code $W2} 一致，避免整列绝对引用拖慢填充。 */
    private static String auxLookupKey(int row) {
        return BnExcelRef.addrAbsCol(BnInventoryExportFormulas.COL_AUX, row);
    }

    /** 有界查找区域（{@code 库位归属!$D$2:$F$N}），不要写成整列 {@code $D:$F}。 */
    private static String locationTable(int locationEndRow) {
        int end = Math.max(locationEndRow, BnSheetLayout.LocationOwner.DATA_START_ROW);
        return BnExcelRef.sheet(BnSheetNames.LOCATION_OWNER) + "!$D$"
                + BnSheetLayout.LocationOwner.DATA_START_ROW + ":$F$" + end;
    }

    static String opoTotal(int row) {
        return BnExcelRef.addr(COL_PO_EXEC, row) + "+" + BnExcelRef.addr(COL_PR_PO, row);
    }
}
