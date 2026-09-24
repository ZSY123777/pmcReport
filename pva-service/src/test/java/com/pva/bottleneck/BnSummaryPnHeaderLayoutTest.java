package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BnSummaryPnHeaderLayoutTest {

    @Test
    void altPnSlotsUnchangedWithoutExtraHeaderRows() {
        int blockFirst = BnSummaryLayout.ROW_DATA_START;
        int modelBefore = BnSummaryLayout.modelStartRow(blockFirst, 0, 0);
        List<Integer> slots = BnSummaryLayout.altPnRowSlots(blockFirst, 1, 0);
        assertEquals(modelBefore, slots.get(0));
        assertEquals(modelBefore + 1, slots.get(1));
        assertEquals(BnSummaryLayout.blockSize(1, 0, 0), BnSummaryLayout.blockSize(1, 0));
    }
}
