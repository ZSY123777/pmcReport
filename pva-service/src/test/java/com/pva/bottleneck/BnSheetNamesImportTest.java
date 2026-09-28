package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnSheetNamesImportTest {

    @Test
    void rdDemandSheetIsExportOnlyNotImportedOnBottleneckUpload() {
        assertFalse(BnSheetNames.isBottleneckImportSheet(BnSheetNames.RD_DEMAND));
        assertTrue(BnSheetNames.isBottleneckImportSheet(BnSheetNames.PROD_PLAN));
        assertTrue(BnSheetNames.bottleneckImportSheets().contains(BnSheetNames.BOM_LIST));
    }
}
