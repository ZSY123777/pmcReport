package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PpWeekWindowTest {

    @Test
    void october21OpensFromThe15th() {
        LocalDate today = LocalDate.of(2026, 10, 21);
        assertEquals(LocalDate.of(2026, 10, 15), PpWeekWindow.weekStart(today));
        assertEquals(LocalDate.of(2026, 10, 8), PpWeekWindow.editableFrom(today));
        assertTrue(PpWeekWindow.openForEdit(LocalDate.of(2026, 10, 8), today));
        assertTrue(PpWeekWindow.openForEdit(LocalDate.of(2026, 10, 15), today));
        assertFalse(PpWeekWindow.openForEdit(LocalDate.of(2026, 10, 1), today));
    }

    @Test
    void october22OpensFromThe15th() {
        LocalDate today = LocalDate.of(2026, 10, 22);
        assertEquals(LocalDate.of(2026, 10, 22), PpWeekWindow.weekStart(today));
        assertEquals(LocalDate.of(2026, 10, 15), PpWeekWindow.editableFrom(today));
        assertTrue(PpWeekWindow.openForEdit(LocalDate.of(2026, 10, 15), today));
        assertTrue(PpWeekWindow.openForEdit(LocalDate.of(2026, 10, 22), today));
        assertFalse(PpWeekWindow.openForEdit(LocalDate.of(2026, 10, 8), today));
    }

    @Test
    void october29IsW5AndOpensFromThe22nd() {
        LocalDate today = LocalDate.of(2026, 10, 29);
        assertEquals(LocalDate.of(2026, 10, 29), PpWeekWindow.weekStart(today));
        assertEquals(LocalDate.of(2026, 10, 22), PpWeekWindow.editableFrom(today));
        assertEquals("202610W5", PpUploadVersion.from(LocalDateTime.of(2026, 10, 29, 9, 0)));
        assertEquals("202610W4", PpUploadVersion.previous("202610W5"));
        assertTrue(PpWeekWindow.openForEdit(LocalDate.of(2026, 10, 22), today));
        assertFalse(PpWeekWindow.openForEdit(LocalDate.of(2026, 10, 15), today));
    }

    @Test
    void fourThursdayMonthHasNoW5() {
        // 2026-02 周四：5/12/19/26 → 只有 W1~W4
        assertEquals(4, PpThursdayWeeks.weekCount(java.time.YearMonth.of(2026, 2)));
        assertEquals("202602W4", PpUploadVersion.from(LocalDateTime.of(2026, 2, 28, 8, 0)));
        assertEquals(LocalDate.of(2026, 2, 26), PpWeekWindow.weekStart(LocalDate.of(2026, 2, 28)));
    }

    @Test
    void anchorsFollowThursdaysInOctober2026() {
        assertEquals(1, PpWeekWindow.weekStart(LocalDate.of(2026, 10, 1)).getDayOfMonth());
        assertEquals(1, PpWeekWindow.weekStart(LocalDate.of(2026, 10, 7)).getDayOfMonth());
        assertEquals(8, PpWeekWindow.weekStart(LocalDate.of(2026, 10, 8)).getDayOfMonth());
        assertEquals(8, PpWeekWindow.weekStart(LocalDate.of(2026, 10, 14)).getDayOfMonth());
        assertEquals(15, PpWeekWindow.weekStart(LocalDate.of(2026, 10, 15)).getDayOfMonth());
        assertEquals(29, PpWeekWindow.weekStart(LocalDate.of(2026, 10, 30)).getDayOfMonth());
    }
}
