package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class PpYieldMatchTest {

    @Test
    void prefersJoinColBThenFactoryThenLegacy() {
        LocalDate day = LocalDate.of(2026, 6, 1);
        Map<String, BigDecimal> yields = Map.of(
                "B:KEY-1200|" + day, new BigDecimal("0.85"),
                "F:P1|550001|1200|" + day, new BigDecimal("0.5"),
                "L:P1|550001|Module|" + day, new BigDecimal("0.1"));
        Map<String, Object> po = Map.of(
                "JoinColB", "KEY-1200",
                "ProjectName", "P1",
                "ProjectCode", "550001",
                "BatchQty", "1200",
                "ProcessStage", "Module");
        BigDecimal y = PpYieldMatch.lookup(yields, po, day);
        assertNotNull(y);
        assertEquals(0, new BigDecimal("0.85").compareTo(y));
    }

    @Test
    void matchesYieldByProjectNameWhenJoinColBPolluted() {
        LocalDate day = LocalDate.of(2026, 10, 15);
        Map<String, BigDecimal> yields = Map.of(
                "B:1.6T OSFP224 2xFR4 6KM|" + day, new BigDecimal("0.9"));
        Map<String, Object> po = Map.of(
                "JoinColB", "1.6T OSFP224 2xFR4 6KM500699-11000LabPlan Output",
                "ProjectName", "1.6T OSFP224 2xFR4 6KM",
                "ProjectCode", "500699-1",
                "BatchQty", "1000",
                "ProcessStage", "光学");
        assertEquals(0, new BigDecimal("0.9").compareTo(PpYieldMatch.lookup(yields, po, day)));
    }
}
