package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpTemplatePeriodCatalogTest {

    @Test
    void bundledDetailTemplateIncludes2026WeekColumns() {
        List<Map<String, Object>> merged = PpTemplatePeriodCatalog.mergeDetailColumns(new ArrayList<>());
        assertFalse(merged.isEmpty(), "template period columns");
        long weeks2026 = merged.stream()
                .filter(c -> "WEEK".equals(String.valueOf(c.get("kind"))))
                .filter(c -> String.valueOf(c.get("label")).trim().startsWith("2026/"))
                .count();
        assertTrue(weeks2026 >= 48, "expected full 2026 week band, got " + weeks2026);
    }

    @Test
    void dbPeriodLabelsOverrideBundledTemplateAtSameColNo() {
        List<Map<String, Object>> fromDb = new ArrayList<>();
        fromDb.add(java.util.Map.of("key", "p53", "label", "2026/10/15", "kind", "WEEK"));
        fromDb.add(java.util.Map.of("key", "p56", "label", "2026/11/8", "kind", "WEEK"));
        List<Map<String, Object>> merged = PpTemplatePeriodCatalog.mergeDetailColumns(fromDb);
        java.util.Map<String, String> labels = merged.stream().collect(Collectors.toMap(
                c -> String.valueOf(c.get("key")),
                c -> String.valueOf(c.get("label")).trim(),
                (a, b) -> a));
        assertEquals("2026/10/15", labels.get("p53"));
        assertEquals("2026/11/8", labels.get("p56"));
    }

    @Test
    void templateSeptember2026WeekLabels() {
        List<Map<String, Object>> merged = PpTemplatePeriodCatalog.mergeDetailColumns(new ArrayList<>());
        List<String> sep = merged.stream()
                .filter(c -> String.valueOf(c.get("label")).contains("2026/9/"))
                .map(c -> c.get("key") + "=" + c.get("label"))
                .collect(Collectors.toList());
        assertTrue(sep.stream().anyMatch(s -> s.startsWith("p48=") && s.contains("9/8")),
                "expected p48 September week in template, got: " + sep);
    }
}
