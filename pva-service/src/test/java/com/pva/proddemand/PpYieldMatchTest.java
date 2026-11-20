package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class PpYieldMatchTest {

    @Test
    void prefersProcessKeyOverProjectNameOnly() {
        LocalDate day = LocalDate.of(2026, 6, 1);
        Map<String, BigDecimal> yields = Map.of(
                "B:P1|" + day, new BigDecimal("0.85"),
                "L:P1|550001|Module|" + day, new BigDecimal("0.5"));
        Map<String, Object> po = Map.of(
                "ProjectName", "P1",
                "ProjectCode", "550001",
                "BatchQty", "1200",
                "LineType", "Lab",
                "ProcessStage", "Module");
        BigDecimal y = PpYieldMatch.lookup(yields, po, day);
        assertNotNull(y);
        assertEquals(0, new BigDecimal("0.5").compareTo(y));
    }

    @Test
    void matchesSameProcessAcrossLineTypes() {
        LocalDate day = LocalDate.of(2026, 10, 15);
        Map<String, BigDecimal> yields = Map.of(
                "L:1.6T|500699-1|光学|" + day, new BigDecimal("0.9"));
        Map<String, Object> poLab = Map.of(
                "ProjectName", "1.6T",
                "ProjectCode", "500699-1",
                "BatchQty", "1000",
                "LineType", "Lab",
                "ProcessStage", "光学");
        Map<String, Object> poMfg = Map.of(
                "ProjectName", "1.6T",
                "ProjectCode", "500699-1",
                "BatchQty", "1000",
                "LineType", "MFG",
                "ProcessStage", "光学");
        assertEquals(0, new BigDecimal("0.9").compareTo(PpYieldMatch.lookup(yields, poLab, day)));
        assertEquals(0, new BigDecimal("0.9").compareTo(PpYieldMatch.lookup(yields, poMfg, day)));
    }

    @Test
    void doesNotRequireFactoryInKey() {
        LocalDate day = LocalDate.of(2026, 6, 1);
        Map<String, BigDecimal> yields = Map.of(
                "F:P1|550001|1200|" + day, new BigDecimal("0.2"),
                "L:P1|550001|Module|" + day, new BigDecimal("0.7"));
        Map<String, Object> po = Map.of(
                "ProjectName", "P1",
                "ProjectCode", "550001",
                "BatchQty", "9999",
                "ProcessStage", "Module");
        assertEquals(0, new BigDecimal("0.7").compareTo(PpYieldMatch.lookup(yields, po, day)));
        assertNull(PpYieldMatch.lookup(Map.of("F:P1|550001|1200|" + day, new BigDecimal("0.2")), po, day));
    }

    @Test
    void rateKeyIsNameCodeProcessDate() {
        LocalDate day = LocalDate.of(2026, 1, 8);
        Map<String, Object> row = Map.of(
                "ProjectName", "A",
                "ProjectCode", "1",
                "BatchQty", "1000",
                "LineType", "Lab",
                "ProcessStage", "Module");
        assertEquals("L:A|1|Module|" + day, PpYieldMatch.rateKey(row, day));
    }
}
