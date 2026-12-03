package com.pva.materialplan;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 缺料管理 · 光学投产汇总：区间解析 / 过期列剔除。
 */
class MpPeriodRangeTest {

    @Test
    void parsesSegmentEndDate() {
        assertEquals(LocalDate.of(2027, 1, 7),
                MpMaintainService.periodEndDate(Integer.valueOf(2027), "1/1`1/7"));
        assertEquals(LocalDate.of(2026, 12, 31),
                MpMaintainService.periodEndDate(Integer.valueOf(2026), "12/22`12/31"));
        assertEquals(LocalDate.of(2027, 2, 28),
                MpMaintainService.periodEndDate(Integer.valueOf(2027), "2/22`2/28"));
        // 闰年 2 月
        assertEquals(LocalDate.of(2028, 2, 29),
                MpMaintainService.periodEndDate(Integer.valueOf(2028), "2/22`2/29"));
    }

    @Test
    void parsesCrossYearSegment() {
        // 12/22`12/31 的 year 是起始年；跨年段（若出现）结束日应落到下一年
        assertEquals(LocalDate.of(2028, 1, 7),
                MpMaintainService.periodEndDate(Integer.valueOf(2027), "12/29`1/7"));
    }

    @Test
    void invalidLabelsAreIgnored() {
        assertNull(MpMaintainService.periodEndDate(Integer.valueOf(2026), ""));
        assertNull(MpMaintainService.periodEndDate(Integer.valueOf(2026), "12/1"));
        assertNull(MpMaintainService.periodEndDate(Integer.valueOf(2026), "abc`def"));
        assertNull(MpMaintainService.periodEndDate(Integer.valueOf(2026), "13/1`13/7"));
    }

    @Test
    void currentPeriodsStartFromToday() {
        List<Map<String, Object>> periods = MpMaintainService.currentPeriods();
        assertNotNull(periods);
        assertTrue(periods.size() >= 4, "至少要有本月剩余 + 后续月份，实际 " + periods.size());
        // 第 1 列的结束日不早于今天（不会返回已经过去的段）
        Map<String, Object> first = periods.get(0);
        LocalDate end = MpMaintainService.periodEndDate((Integer) first.get("year"),
                String.valueOf(first.get("label")));
        assertNotNull(end);
        assertTrue(!end.isBefore(LocalDate.now()), "首列不应是已过去的区间: " + first);
        // 列号连续
        for (int i = 0; i < periods.size(); i++) {
            assertEquals(Integer.valueOf(i + 1), periods.get(i).get("colNo"));
        }
    }
}
