package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpUploadVersionTest {

    @Test
    void sortKeyOrdersWeekVersions() {
        assertTrue(PpUploadVersion.sortKey("202609W4") < PpUploadVersion.sortKey("202610W3"));
        assertTrue(PpUploadVersion.sortKey("202610W2") < PpUploadVersion.sortKey("202610W3"));
    }

    @Test
    void versionTakesThisWeeksThursday() {
        // 2026-11-09（周一）~ 11-15（周日）这周的周四是 11.12 = 11 月第 2 个周四 → 202611W2
        assertEquals("202611W2", PpUploadVersion.from(LocalDateTime.of(2026, 11, 9, 6, 0)));
        assertEquals("202611W2", PpUploadVersion.from(LocalDateTime.of(2026, 11, 11, 12, 0)));
        assertEquals("202611W2", PpUploadVersion.from(LocalDateTime.of(2026, 11, 15, 23, 0)));
        // 2026-11-02（周一）那周的周四是 11.5 → 202611W1
        assertEquals("202611W1", PpUploadVersion.from(LocalDateTime.of(2026, 11, 2, 6, 0)));
        // 跨月：2026-09-28（周一）那周的周四是 10.1 → 202610W1（10 月从上月末周一起就有 W1）
        assertEquals("202610W1", PpUploadVersion.from(LocalDateTime.of(2026, 9, 28, 6, 0)));
        // 5 周四月份：2026-10-26（周一）那周的周四是 10.29 → 202610W5
        assertEquals("202610W5", PpUploadVersion.from(LocalDateTime.of(2026, 10, 26, 6, 0)));
        // 周四当天与周末同版
        assertEquals("202610W5", PpUploadVersion.from(LocalDateTime.of(2026, 10, 29, 9, 0)));
        assertEquals("202602W4", PpUploadVersion.from(LocalDateTime.of(2026, 2, 28, 8, 0)));
    }
}
