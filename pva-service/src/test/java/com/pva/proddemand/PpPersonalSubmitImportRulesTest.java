package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PpPersonalSubmitImportRulesTest {

    private static PpPeriodHeader weekCol(LocalDate date) {
        return PpPeriodHeader.importWeek(100, date);
    }

    @Test
    void closedWeekChangeIsSkippedEvenWhenQtyDiffers() {
        LocalDate today = LocalDate.of(2026, 10, 28);
        PpPeriodHeader oct1 = weekCol(LocalDate.of(2026, 10, 1));
        assertEquals(PpProdDetailSubmitImporter.WeekPatchOutcome.SKIP_CLOSED,
                PpProdDetailSubmitImporter.weekQtyPatchOutcome(oct1, today, false, false,
                        BigDecimal.valueOf(999), BigDecimal.ZERO));
    }

    @Test
    void openWeekFromOct15IsPatchedWhenQtyChanges() {
        LocalDate today = LocalDate.of(2026, 10, 28);
        PpPeriodHeader oct15 = weekCol(LocalDate.of(2026, 10, 15));
        assertEquals(PpProdDetailSubmitImporter.WeekPatchOutcome.PATCH,
                PpProdDetailSubmitImporter.weekQtyPatchOutcome(oct15, today, false, false,
                        BigDecimal.valueOf(10), BigDecimal.ONE));
    }

    @Test
    void openWeekUnchangedQtyIsIgnored() {
        LocalDate today = LocalDate.of(2026, 10, 28);
        PpPeriodHeader oct22 = weekCol(LocalDate.of(2026, 10, 22));
        BigDecimal v = BigDecimal.valueOf(5);
        assertEquals(PpProdDetailSubmitImporter.WeekPatchOutcome.UNCHANGED,
                PpProdDetailSubmitImporter.weekQtyPatchOutcome(oct22, today, false, false, v, v));
    }

    @Test
    void formulaCellWithoutNoteChangeIsIgnored() {
        LocalDate today = LocalDate.of(2026, 10, 28);
        PpPeriodHeader oct22 = weekCol(LocalDate.of(2026, 10, 22));
        assertEquals(PpProdDetailSubmitImporter.WeekPatchOutcome.UNCHANGED,
                PpProdDetailSubmitImporter.weekQtyPatchOutcome(oct22, today, true, false, null, null));
    }

    @Test
    void storedWeekColUsesPeriodDateNotExcelPhysicalCol() {
        // Excel 物理列 99 上的 10/15，入库列号应落到固定布局的 10/15，而不是 99。
        PpPeriodHeader excelCol99 = PpPeriodHeader.importWeek(99, LocalDate.of(2026, 10, 15));
        PpVersionPeriodLayout.Context layout = PpVersionPeriodLayout.fromVersion("202610W3");
        int stored = PpProdDetailSubmitImporter.storedWeekColNo(excelCol99, layout);
        int expect = layout.resolveWeekColNo(LocalDate.of(2026, 10, 15));
        assertEquals(expect, stored);
        assertEquals(expect, PpFixedPeriodLayout.colNoForWeekDate(LocalDate.of(2026, 10, 15),
                layout.baseYear, layout.prependPriorDec22));
    }
}
