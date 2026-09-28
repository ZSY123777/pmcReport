package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** q224：9 颗替代料须各占一行 I~K，块顶表头 + 机种行容量。 */
class BnSummaryQ224LayoutTest {

    @Test
    void q224NineMembersFitPlanTwoOtherTwoDetailSlots() {
        assertEquals(6, BnSummaryLayout.altInventorySlotCount(2, 2));
        assertEquals(3, BnSummaryLayout.altExtraPnHeaderRows(9, 2, 2));
        int blockFirst = 100;
        int pnHeader = BnSummaryLayout.altExtraPnHeaderRows(9, 2, 2);
        List<Integer> slots = BnSummaryLayout.altInventoryRowSlots(blockFirst, pnHeader, 2, 2);
        assertEquals(9, slots.size());
        int detailStart = BnSummaryLayout.otherDetailStartRow(blockFirst, pnHeader, 2, 2);
        int detailEnd = detailStart + 2 * 2 - 1;
        for (int row : slots) {
            assertTrue(row < detailStart || row > detailEnd,
                    "alt inventory must not sit in collapsed other-model detail rows, got " + row);
        }
    }

    @Test
    void combinedStockMatchesDbSumsForSampleMembers() {
        BnIntegrateValues values = BnIntegrateValues.load(new org.springframework.jdbc.core.JdbcTemplate() {
            @Override
            public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
                return requiredType.cast(Integer.valueOf(0));
            }

            @Override
            public java.util.List<java.util.Map<String, Object>> queryForList(String sql, Object... args) {
                if (sql.contains("BN_AltGroup")) {
                    return java.util.List.of(
                            row("BomMaterialNo", "204-0269-A1", "AltGroup", "q224"),
                            row("BomMaterialNo", "204-0269-D1", "AltGroup", "q224"));
                }
                if (sql.contains("BN_Inventory")) {
                    return java.util.List.of(
                            inv("204-0269-A1", 180),
                            inv("204-0269-D1", 1308));
                }
                return java.util.List.of();
            }
        }, "admin");
        assertEquals(new BigDecimal("1488"), values.summaryStockQtyCombined("204-0269-A1"));
    }

    private static java.util.Map<String, Object> row(Object... kv) {
        java.util.Map<String, Object> m = new java.util.HashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return m;
    }

    private static java.util.Map<String, Object> inv(String pn, int stk) {
        java.util.Map<String, Object> m = new java.util.HashMap<>();
        m.put("MaterialNo", pn);
        m.put("Plant", "1000");
        m.put("LineSide", "RD");
        m.put("StockQty", BigDecimal.valueOf(stk));
        m.put("PrPoInReview", BigDecimal.ZERO);
        m.put("RdOpr", BigDecimal.ZERO);
        m.put("PoInExecution", BigDecimal.ZERO);
        m.put("OpoTotal", BigDecimal.ZERO);
        return m;
    }
}
