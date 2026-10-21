package com.poi.deploy;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class DeployReleaseOrderTest {

    @Test
    void newestBuildTimeFirst_octoberBeforeSeptemberDespiteVersionString() {
        List<String[]> rows = new ArrayList<>(Arrays.asList(
                new String[]{"923001", "2026-09-23T16:38:19+08:00"},
                new String[]{"1012001", "2026-10-12T09:30:25+08:00"},
                new String[]{"1009001", "2026-10-09T13:21:50+08:00"},
                new String[]{"918002", "2026-09-18T17:05:11+08:00"}
        ));
        rows.sort((a, b) -> DeployReleaseOrder.compareNewestFirst(a[1], 0L, a[0], b[1], 0L, b[0]));
        assertEquals("1012001", rows.get(0)[0]);
        assertEquals("1009001", rows.get(1)[0]);
        assertEquals("923001", rows.get(2)[0]);
        assertEquals("918002", rows.get(3)[0]);
    }

    @Test
    void missingBuildTime_usesMonthDaySequenceNotLexicographicName() {
        int cmp = DeployReleaseOrder.compareNewestFirst("", 0L, "1012001", "", 0L, "923001");
        assertEquals(true, cmp < 0);
        assertEquals(true, DeployVersionIdFormat.chronologyRank("1012001")
                > DeployVersionIdFormat.chronologyRank("923001"));
    }
}
