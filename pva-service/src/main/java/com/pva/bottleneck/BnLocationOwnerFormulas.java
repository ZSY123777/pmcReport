package com.pva.bottleneck;

/** 库位归属 Sheet：辅助列 {@code =A2&B2}（工厂+库位），供库存 VLOOKUP。 */
final class BnLocationOwnerFormulas {

    static final int COL_PLANT = 1;
    static final int COL_STORAGE = 2;
    static final int COL_AUX = 4;

    private BnLocationOwnerFormulas() {
    }

    static String auxKey(int row) {
        return BnExcelRef.addr(COL_PLANT, row) + "&" + BnExcelRef.addr(COL_STORAGE, row);
    }
}
