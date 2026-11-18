package com.pva.service;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PvaWorkbookSpecialAdjTest {

  @Test
  void specialAdjYExcludedFromAllConsumePivotRules() {
    Map<String, Object> row = new HashMap<>();
    row.put("SpecialAdj", "Y");
    row.put("WoYear2025", "");
    assertTrue(PvaWorkbookLogic.shouldExcludeConsumeRowForTest(row));
    assertFalse(PvaWorkbookLogic.isDetailPivotRowForTest(row));
  }

  @Test
  void specialAdjCdCountsAsDetailPivot() {
    Map<String, Object> row = new HashMap<>();
    row.put("SpecialAdj", "cd");
    row.put("WoYear2025", "");
    assertFalse(PvaWorkbookLogic.shouldExcludeConsumeRowForTest(row));
    assertTrue(PvaWorkbookLogic.isDetailPivotRowForTest(row));
  }

  @Test
  void blankSpecialAdjStillDetailPivotWhenWoYearBlank() {
    Map<String, Object> row = new HashMap<>();
    row.put("SpecialAdj", "(空白)");
    row.put("WoYear2025", "(blank)");
    assertFalse(PvaWorkbookLogic.shouldExcludeConsumeRowForTest(row));
    assertTrue(PvaWorkbookLogic.isDetailPivotRowForTest(row));
  }
}
