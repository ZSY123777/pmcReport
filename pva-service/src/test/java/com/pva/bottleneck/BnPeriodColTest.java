package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BnPeriodColTest {

    @Test
    void arrivalExportFillsGapFromProdTimelineWithSequentialCols() {
        List<BnPeriodCol> prod = List.of(
                new BnPeriodCol(7, "9/1`9/7"),
                new BnPeriodCol(8, "9/8`9/14"),
                new BnPeriodCol(10, "9/22`9/28"));
        List<BnPeriodCol> arrival = List.of(
                new BnPeriodCol(2, "9/1`9/7"),
                new BnPeriodCol(5, "9/22`9/28"));
        List<BnPeriodCol> merged = BnPeriodCol.arrivalExportPeriods(arrival, prod, List.of(), List.of());
        assertEquals(3, merged.size());
        assertEquals(BnSheetLayout.ArrivalPlan.FIRST_PERIOD_COL, merged.get(0).col);
        assertEquals(BnPeriodUtil.canonicalPeriodLabel("9/1`9/7"), merged.get(0).label);
        assertEquals(BnSheetLayout.ArrivalPlan.FIRST_PERIOD_COL + 1, merged.get(1).col);
        assertEquals(BnPeriodUtil.canonicalPeriodLabel("9/8`9/14"), merged.get(1).label);
        assertEquals(BnSheetLayout.ArrivalPlan.FIRST_PERIOD_COL + 2, merged.get(2).col);
        assertEquals(BnPeriodUtil.canonicalPeriodLabel("9/22`9/28"), merged.get(2).label);
    }

    @Test
    void arrivalExportDoesNotPlaceProdColNumbersOnSheet() {
        List<BnPeriodCol> prod = List.of(new BnPeriodCol(40, "Nov-27"));
        List<BnPeriodCol> arrival = List.of(new BnPeriodCol(3, "1/1`1/7"));
        List<BnPeriodCol> out = BnPeriodCol.arrivalExportPeriods(arrival, prod, List.of(), List.of());
        assertEquals(1, out.size());
        assertEquals(2, out.get(0).col);
        assertEquals(BnPeriodUtil.canonicalPeriodLabel("1/1`1/7"), out.get(0).label);
    }
}
