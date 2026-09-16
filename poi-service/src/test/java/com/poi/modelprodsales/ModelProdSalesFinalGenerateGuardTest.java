package com.poi.modelprodsales;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesFinalGenerateGuardTest {

    @Test
    void secondCallerAllowedWhileFirstHeld() throws Exception {
        try (AutoCloseable ignored = ModelProdSalesFinalGenerateGuard.tryEnter("alice")) {
            assertFalse(ModelProdSalesFinalGenerateGuard.isHeld());
            try (AutoCloseable ignored2 = ModelProdSalesFinalGenerateGuard.tryEnter("bob")) {
                Map<String, Object> snap = ModelProdSalesFinalGenerateGuard.snapshot();
                assertEquals(Boolean.FALSE, snap.get("busy"));
            }
        }
        assertFalse(ModelProdSalesFinalGenerateGuard.isHeld());
    }

    @Test
    void concurrentTryEnterBothSucceed() throws Exception {
        CountDownLatch started = new CountDownLatch(2);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger ok = new AtomicInteger();

        Runnable run = () -> {
            try (AutoCloseable ignored = ModelProdSalesFinalGenerateGuard.tryEnter("u")) {
                started.countDown();
                release.await(5, TimeUnit.SECONDS);
                ok.incrementAndGet();
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        };

        Thread first = new Thread(run);
        Thread second = new Thread(run);
        first.start();
        second.start();
        assertTrue(started.await(5, TimeUnit.SECONDS));
        release.countDown();
        first.join(5000);
        second.join(5000);
        assertEquals(2, ok.get());
    }
}
