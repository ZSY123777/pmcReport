package com.pva.excel;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PvaBulkDataTest {

    @Test
    void opoDecimalScalesMatchSqlTable() {
        assertEquals(4, PvaBulkData.decimalScaleForColumn("NetPrice"));
        assertEquals(4, PvaBulkData.decimalScaleForColumn("LocalCurrencyMaterialAmt"));
        assertEquals(3, PvaBulkData.decimalScaleForColumn("PoQty"));
        assertEquals(3, PvaBulkData.decimalScaleForColumn("OpenQty"));
        assertEquals(5, PvaBulkData.decimalScaleForColumn("LocalCurrencyRate"));
        assertEquals(5, PvaBulkData.decimalScaleForColumn("UsdRate"));
    }
}
