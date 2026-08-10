package com.poi.bottleneck;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BottleneckIntegrateServiceImplTest {

    @Test
    void resolveOutputExtension_matchesUpload() {
        assertEquals(".xlsm", BottleneckIntegrateServiceImpl.resolveOutputExtension("瓶颈明细汇总_6.24.xlsm"));
        assertEquals(".xlsx", BottleneckIntegrateServiceImpl.resolveOutputExtension("汇总.xlsx"));
        assertEquals(".xlsx", BottleneckIntegrateServiceImpl.resolveOutputExtension("旧表.xls"));
        assertEquals(".xlsx", BottleneckIntegrateServiceImpl.resolveOutputExtension(null));
    }
}
