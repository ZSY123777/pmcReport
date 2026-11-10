package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.LinkedHashMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpSummaryFormulasTest {

    @Test
    void parsesBareMonthDayWithYear() {
        assertEquals(LocalDate.of(2025, 5, 1), PpSummaryFormulas.parseLooseDate(" 5/1", 2025));
        assertEquals(LocalDate.of(2026, 1, 1), PpSummaryFormulas.parseLooseDate("2026/1/1", null));
    }

    @Test
    void coherentSectionOnlySumsCoherentFamily() {
        PpSheetLayout layout = PpSheetLayout.forNameMap(names(), true);
        String f = PpSummaryFormulas.sumifs("'投产明细（填写）'", 4, 2, 4, 100, 15, layout, "相干",
                "1000", "Lab", "Module");
        assertTrue(f.startsWith("SUMIFS("));
        assertTrue(f.contains(",\"相干\""));
        assertFalse(f.contains("*相干*"));
        assertTrue(f.contains("\"1000\""));
        assertTrue(f.contains("\"Lab\""));
        assertTrue(f.contains("\"Module\""));
        assertTrue(f.contains(",C4"));
    }

    @Test
    void nonCoherentSectionExcludesCoherentFamily() {
        PpSheetLayout layout = PpSheetLayout.forNameMap(names(), true);
        String f = PpSummaryFormulas.sumifs("'投产明细（填写）'", 8, 2, 4, 100, 15, layout, "非相干",
                "1000", "Lab", "Module");
        assertTrue(f.startsWith("SUMIFS("));
        assertTrue(f.contains("-SUMIFS("));
        assertTrue(f.contains(",\"相干\""));
        assertFalse(f.contains("*相干*"));
        assertTrue(f.contains("\"1000\""));
        assertTrue(f.contains("\"Module\""));
    }

    @Test
    void sectionMarkerPrefersNonCoherent() {
        assertEquals("非相干", PpSummaryFormulas.markerOf("非相干"));
        assertEquals("相干", PpSummaryFormulas.markerOf("相干产品"));
    }

    @Test
    void weekHeaderWithYear_isNotJunk() {
        assertFalse(PpExportSummarySheets.isSummaryJunkHeaderText("2026/10/15"));
    }

    @Test
    void parseRowKeyReadsFactoryLineProcess() {
        assertEquals("1000", PpSummaryFormulas.parseRowKey("1000Lab   Module")[0]);
        assertEquals("Lab", PpSummaryFormulas.parseRowKey("1000Lab   Module")[1]);
        assertEquals("Module", PpSummaryFormulas.parseRowKey("1000Lab   Module")[2]);
        assertEquals("光学", PpSummaryFormulas.parseRowKey("5000MFG  光学")[2]);
        assertEquals("1000-XJY", PpSummaryFormulas.parseRowKey("1000-XJY  Module")[0]);
    }

    private static java.util.Map<String, Integer> names() {
        java.util.Map<String, Integer> cols = new LinkedHashMap<>();
        cols.put("产品组", 3);
        cols.put("厂区", 7);
        cols.put("线别", 8);
        cols.put("制程", 9);
        cols.put("Item", 12);
        return cols;
    }
}
