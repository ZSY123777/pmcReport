package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class PpPeriodHeaderTest {

    @Test
    void parseWeekLabelAcceptsDoubleSlashTypos() {
        LocalDate d = PpPeriodHeader.parseWeekLabel(" 2026//9/8 ");
        assertNotNull(d);
        assertEquals(LocalDate.of(2026, 9, 8), d);
        assertEquals("2026/9/8", PpPeriodHeader.formatWeekLabel(d));
    }
}
