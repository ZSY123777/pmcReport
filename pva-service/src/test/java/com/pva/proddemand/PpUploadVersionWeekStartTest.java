package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PpUploadVersionWeekStartTest {

    @Test
    void weekPeriodStart_w3_is15th() {
        assertEquals(LocalDate.of(2026, 10, 15), PpUploadVersion.weekPeriodStart("202610W3"));
    }

    @Test
    void weekPeriodStart_w5_is29th_whenOctober2026() {
        assertEquals(LocalDate.of(2026, 10, 29), PpUploadVersion.weekPeriodStart("202610W5"));
    }

    @Test
    void previous_w1_goesToPrevMonthLastThursdayWeek() {
        // 2026-09 周四：3/10/17/24 → 4 周 → W1 上一版为 202609W4
        assertEquals("202609W4", PpUploadVersion.previous("202610W1"));
        // 2026-11 W1 → 上月 10 有 5 周四 → 202610W5
        assertEquals("202610W5", PpUploadVersion.previous("202611W1"));
    }
}
