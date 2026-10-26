package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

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
    void october22OpensFromThe22nd() {
        LocalDate today = LocalDate.of(2026, 10, 22);
        assertEquals(LocalDate.of(2026, 10, 22), PpWeekWindow.weekStart(today));
        assertEquals(LocalDate.of(2026, 10, 15), PpWeekWindow.editableFrom(today));
        assertTrue(PpWeekWindow.openForEdit(LocalDate.of(2026, 10, 15), today));
        assertTrue(PpWeekWindow.openForEdit(LocalDate.of(2026, 10, 22), today));
        assertFalse(PpWeekWindow.openForEdit(LocalDate.of(2026, 10, 8), today));
    }

    @Test
    void anchorsFollowTheMonthSplit() {
        assertEquals(1, PpWeekWindow.weekStart(LocalDate.of(2026, 10, 1)).getDayOfMonth());
        assertEquals(1, PpWeekWindow.weekStart(LocalDate.of(2026, 10, 7)).getDayOfMonth());
        assertEquals(8, PpWeekWindow.weekStart(LocalDate.of(2026, 10, 8)).getDayOfMonth());
        assertEquals(8, PpWeekWindow.weekStart(LocalDate.of(2026, 10, 14)).getDayOfMonth());
        assertEquals(15, PpWeekWindow.weekStart(LocalDate.of(2026, 10, 15)).getDayOfMonth());
        assertEquals(22, PpWeekWindow.weekStart(LocalDate.of(2026, 2, 28)).getDayOfMonth());
    }
}
