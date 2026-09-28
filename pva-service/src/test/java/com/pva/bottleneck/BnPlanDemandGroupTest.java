package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BnPlanDemandGroupTest {

    @Test
    void periodRow1MapsToDemandSummaryGroup() {
        assertEquals(BnDemandSummaryValues.GROUP_BN_ALLOC,
                BnPeriodLayout.normalizePeriodGroupCaption("瓶颈分配-物料"));
        assertEquals(BnDemandSummaryValues.GROUP_OPTICAL_DP,
                BnPeriodLayout.normalizePeriodGroupCaption("光学投产-DP"));
        assertEquals(BnDemandSummaryValues.GROUP_BN_ALLOC,
                BnPeriodLayout.normalizePeriodGroupCaption("精准分配"));
    }

    @Test
    void bandFallbackMatchesRefTemplate() {
        assertEquals(BnDemandSummaryValues.GROUP_BN_ALLOC,
                BnPeriodLayout.demandSummaryGroup(BnPeriodLayout.PeriodBand.RANGE));
        assertEquals(BnDemandSummaryValues.GROUP_BN_ALLOC,
                BnPeriodLayout.demandSummaryGroup(BnPeriodLayout.PeriodBand.PRE_ALLOC));
        assertEquals(BnDemandSummaryValues.GROUP_OPTICAL_DP,
                BnPeriodLayout.demandSummaryGroup(BnPeriodLayout.PeriodBand.DP_EARLY));
    }
}
