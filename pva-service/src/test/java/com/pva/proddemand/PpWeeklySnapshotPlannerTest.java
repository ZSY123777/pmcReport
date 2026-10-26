package com.pva.proddemand;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PpWeeklySnapshotPlannerTest {

    @Test
    void plan_sameWeekBucket_overwrites() {
        Map<String, Object> plan = PpWeeklySnapshotPlanner.plan(
                "202610W3",
                LocalDateTime.of(2026, 10, 20, 3, 0));
        assertEquals("clone", plan.get("action"));
        assertEquals("202610W3", plan.get("targetVersion"));
    }

    @Test
    void plan_newWeek_clonesFromLatest() {
        Map<String, Object> plan = PpWeeklySnapshotPlanner.plan(
                "202610W3",
                LocalDateTime.of(2026, 10, 27, 3, 0));
        assertEquals("clone", plan.get("action"));
        assertEquals("202610W4", plan.get("targetVersion"));
        assertEquals("202610W3", plan.get("sourceVersion"));
    }
}
