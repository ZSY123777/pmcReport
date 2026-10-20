package com.pva.excel;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PvaBulkDataTest {

    @Test
    void opoDecimalScalesMatchSqlTable() {
        assertEquals(16, PvaBulkData.decimalScaleForColumn("NetPrice"));
        assertEquals(16, PvaBulkData.decimalScaleForColumn("LocalCurrencyMaterialAmt"));
        assertEquals(16, PvaBulkData.decimalScaleForColumn("PoQty"));
        assertEquals(16, PvaBulkData.decimalScaleForColumn("OpenQty"));
        assertEquals(16, PvaBulkData.decimalScaleForColumn("LocalCurrencyRate"));
        assertEquals(16, PvaBulkData.decimalScaleForColumn("UsdRate"));
        assertEquals(38, PvaBulkData.decimalPrecision("NetPrice"));
    }
}
