package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpFixedPeriodLayoutTest {

    @Test
    void weekColNumbersMatchLegacyExcelLayoutFor2026() {
        int y = 2026;
        assertEquals(14, PpFixedPeriodLayout.colNoForYearTotal(2026, y));
        assertEquals(53, PpFixedPeriodLayout.colNoForWeekDate(LocalDate.of(2026, 10, 15), y, false));
        assertEquals(54, PpFixedPeriodLayout.colNoForWeekDate(LocalDate.of(2026, 10, 22), y, false));
        assertEquals(55, PpFixedPeriodLayout.colNoForWeekDate(LocalDate.of(2026, 11, 1), y, false));
        assertEquals(56, PpFixedPeriodLayout.colNoForWeekDate(LocalDate.of(2026, 11, 8), y, false));
    }

    @Test
    void yieldWeekColNumbersStartAtP14WithoutYearTotalColumn() {
        int y = 2026;
        assertEquals(14, PpFixedPeriodLayout.colNoForWeekDate(LocalDate.of(2026, 1, 1), y, false, true));
        assertEquals(15, PpFixedPeriodLayout.colNoForWeekDate(LocalDate.of(2026, 1, 8), y, false, true));
        assertEquals(14, PpVersionPeriodLayout.fromVersion("202612W4").resolveWeekColNoYield(
                LocalDate.of(2026, 1, 1)));
        List<Map<String, Object>> yieldCols = PpVersionPeriodLayout.fromVersion("202612W4").yieldPeriodColumns();
        Map<String, String> byKey = yieldCols.stream().collect(Collectors.toMap(
                c -> String.valueOf(c.get("key")),
                c -> String.valueOf(c.get("labelFull")).trim(),
                (a, b) -> a));
        assertEquals("2026/1/1", byKey.get("p14"));
    }

    @Test
    void jan2027VersionPrependsDec22AndMaps2027Weeks() {
        PpVersionPeriodLayout.Context ctx = PpVersionPeriodLayout.fromVersion("202701W1");
        assertTrue(ctx.prependPriorDec22);
        assertEquals(2027, ctx.baseYear);
        assertEquals(15, ctx.resolveWeekColNo(LocalDate.of(2026, 12, 22)));
        assertEquals(16, ctx.resolveWeekColNo(LocalDate.of(2027, 1, 1)));
        assertEquals(64, ctx.resolveWeekColNo(LocalDate.of(2028, 1, 1)));
    }

    @Test
    void foldPolicyMatchesW1W2OffW3On() {
        assertTrue(!PpVersionPeriodLayout.fromVersion("202701W1").periodFoldEnabled());
        assertTrue(!PpVersionPeriodLayout.fromVersion("202701W2").periodFoldEnabled());
        assertTrue(PpVersionPeriodLayout.fromVersion("202701W3").periodFoldEnabled());
    }

    @Test
    void detailColumnsFor202612W4Use2026Total() {
        List<Map<String, Object>> cols = PpVersionPeriodLayout.fromVersion("202612W4").detailPeriodColumns();
        Map<String, String> labels = cols.stream().collect(Collectors.toMap(
                c -> String.valueOf(c.get("key")),
                c -> String.valueOf(c.get("label")).trim(),
                (a, b) -> a));
        assertEquals("2026 Total", labels.get("p14"));
        assertEquals("2026/10/15", labels.get("p53"));
        assertTrue(labels.containsValue("JAN-26"));
        assertTrue(labels.containsValue("DEC-26"));
        assertTrue(labels.containsValue("JAN-27"));
        assertEquals("2026 Total", labels.get("p123"));
        assertEquals("2027 Total", labels.get("p136"));
        assertEquals(PpFixedPeriodLayout.colNoForMonthBand("JAN-26", 2026, false),
                PpFixedPeriodLayout.detailRollupStartColNo(false));
        assertEquals(PpFixedPeriodLayout.colNoForMonthBand("JAN-27", 2026, false),
                PpFixedPeriodLayout.colNoForMonthBand("FEB-27", 2026, false) - 1);
    }

    @Test
    void monthBandLabelUsesEnglishTag() {
        assertEquals("DEC-27", PpFixedPeriodLayout.monthBandLabel(LocalDate.of(2027, 12, 22)));
        assertEquals("JAN-27", PpFixedPeriodLayout.monthBandLabel(LocalDate.of(2027, 1, 8)));
    }
}
