package com.pva.dataclean;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DataCleanArchiveStoreRdNameTest {

    @Test
    void recognizesRdDemandFileNames() {
        assertTrue(DataCleanRdDemandWorkbook.isRdDemandFileName("RD物料总需求--2026.xlsx"));
        assertTrue(DataCleanRdDemandWorkbook.isRdDemandFileName("RD总需求%某版.xlsm"));
        assertFalse(DataCleanRdDemandWorkbook.isRdDemandFileName("瓶颈明细.xlsx"));
        assertTrue(DataCleanArchiveStore.isRdDemandWorkbookName("RD物料总需求--2026.xlsx"));
    }
}