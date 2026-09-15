package com.poi.bottleneck;

import com.poi.bottleneck.integrate.BottleneckIntegrateProgressTracker;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BottleneckIntegrateProgressTrackerTest {

    @AfterEach
    void tearDown() {
        BottleneckIntegrateProgressTracker.reset();
    }

    @Test
    void advancesMonotonicallyDuringRun() {
        BottleneckIntegrateProgressTracker.begin("formula");
        BottleneckIntegrateProgressTracker.onStep("init", "开始解析");
        assertEquals(1, BottleneckIntegrateProgressTracker.snapshot().getStepIndex());

        BottleneckIntegrateProgressTracker.onStep("Cache", "L1Meta");
        assertEquals(2, BottleneckIntegrateProgressTracker.snapshot().getStepIndex());

        BottleneckIntegrateProgressTracker.onStep("output", "开始机型 2/5：A");
        assertEquals(3, BottleneckIntegrateProgressTracker.snapshot().getStepIndex());

        BottleneckIntegrateProgressTracker.onStep("落盘", "写入完成");
        assertEquals(4, BottleneckIntegrateProgressTracker.snapshot().getStepIndex());

        BottleneckIntegrateProgressTracker.end(true, "完成");
        BottleneckIntegrateProgressTracker.Snapshot done = BottleneckIntegrateProgressTracker.snapshot();
        assertTrue(done.isFinished());
        assertTrue(done.isSuccess());
        assertEquals(5, done.getStepIndex());
    }

    @Test
    void concurrentJobsKeepIndependentProgress() {
        String a = BottleneckIntegrateProgressTracker.begin("formula", "job-a");
        String b = BottleneckIntegrateProgressTracker.begin("value", "job-b");
        BottleneckIntegrateProgressTracker.bind(a);
        BottleneckIntegrateProgressTracker.onStep("Cache", "A");
        BottleneckIntegrateProgressTracker.bind(b);
        BottleneckIntegrateProgressTracker.onStep("落盘", "B");
        assertEquals(2, BottleneckIntegrateProgressTracker.snapshot("job-a").getStepIndex());
        assertEquals(4, BottleneckIntegrateProgressTracker.snapshot("job-b").getStepIndex());
    }
}
