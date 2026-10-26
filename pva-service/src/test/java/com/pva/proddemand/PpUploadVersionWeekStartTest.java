package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PpUploadVersionWeekStartTest {

    @Test
    void weekPeriodStart_w3_is15th() {
        assertEquals(LocalDate.of(2026, 10, 15), PpUploadVersion.weekPeriodStart("202610W3"));
    }
}
