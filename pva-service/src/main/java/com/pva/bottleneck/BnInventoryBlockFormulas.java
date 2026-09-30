package com.pva.bottleneck;

/** 库存禁用 Sheet：线边列按库位归属查出部门，供分机种只扣 RD 禁用。 */
final class BnInventoryBlockFormulas {

    static final int COL_PLANT = 1;
    static final int COL_STORAGE = 6;
    /** T 列，不占用原表 A–S。 */
    static final int COL_LINE = 20;

    private BnInventoryBlockFormulas() {
    }

    static String lineSide(int row) {
        String key = BnExcelRef.addr(COL_PLANT, row) + "&" + BnExcelRef.addr(COL_STORAGE, row);
        String owner = BnExcelRef.sheet(BnSheetNames.LOCATION_OWNER);
        return "IFERROR(VLOOKUP(" + key + "," + owner + "!$D:$F,2,0),\"\")";
    }
}
