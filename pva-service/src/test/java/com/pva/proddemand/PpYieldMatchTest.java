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
    void matchesYieldByLineScope() {
        LocalDate day = LocalDate.of(2026, 6, 1);
        Map<String, BigDecimal> yields = Map.of(
                "L:P1|550001|Module|mfg|" + day, new BigDecimal("0.88"),
                "L:P1|550001|Module|lab|" + day, new BigDecimal("0.77"));
        Map<String, Object> poMfg = Map.of(
                "ProjectName", "P1",
                "ProjectCode", "550001",
                "ProcessStage", "Module",
                "LineType", "MFG",
                "BatchQty", "1000");
        Map<String, Object> poLab = Map.of(
                "ProjectName", "P1",
                "ProjectCode", "550001",
                "ProcessStage", "Module",
                "LineType", "Lab",
                "BatchQty", "1000");
        assertEquals(0, new BigDecimal("0.88").compareTo(PpYieldMatch.lookup(yields, poMfg, day)));
        assertEquals(0, new BigDecimal("0.77").compareTo(PpYieldMatch.lookup(yields, poLab, day)));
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

    @Test
    void xjyUses1000FactoryYield() {
        LocalDate day = LocalDate.of(2026, 10, 1);
        Map<String, BigDecimal> yields = Map.of(
                "F:1.6T OSFP224 2xFR4 6KM|500613-2|1000|" + day, new BigDecimal("0.9"));
        Map<String, Object> po = Map.of(
                "ProjectName", "1.6T OSFP224 2xFR4 6KM",
                "ProjectCode", "500613-2",
                "BatchQty", "1000-XJY",
                "ProcessStage", "Module",
                "LineType", "Lab");
        assertEquals(0, new BigDecimal("0.9").compareTo(PpYieldMatch.lookup(yields, po, day)));
    }
}
