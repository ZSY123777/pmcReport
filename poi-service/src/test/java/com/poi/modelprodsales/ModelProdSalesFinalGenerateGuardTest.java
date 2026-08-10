package com.poi.modelprodsales;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModelProdSalesFinalGenerateGuardTest {

    @Test
    void secondCallerRejectedWhileHeld() throws Exception {
        try (AutoCloseable ignored = ModelProdSalesFinalGenerateGuard.tryEnter("alice")) {
            assertTrue(ModelProdSalesFinalGenerateGuard.isHeld());
            assertEquals("alice", ModelProdSalesFinalGenerateGuard.holder());
            IllegalStateException ex = assertThrows(IllegalStateException.class,
                    () -> ModelProdSalesFinalGenerateGuard.tryEnter("bob"));
            assertTrue(ex.getMessage().contains("alice"), ex.getMessage());
            assertTrue(ex.getMessage().contains("产销表"), ex.getMessage());

            Map<String, Object> snap = ModelProdSalesFinalGenerateGuard.snapshot();
            assertEquals(Boolean.TRUE, snap.get("busy"));
            assertEquals("alice", snap.get("holder_username"));
            assertTrue(snap.get("elapsed_sec") instanceof Number);
        }
        assertFalse(ModelProdSalesFinalGenerateGuard.isHeld());
        assertEquals(Boolean.FALSE, ModelProdSalesFinalGenerateGuard.snapshot().get("busy"));
    }

    @Test
    void releasedAllowsNextCaller() throws Exception {
        try (AutoCloseable ignored = ModelProdSalesFinalGenerateGuard.tryEnter("alice")) {
            // hold then release
        }
        try (AutoCloseable ignored = ModelProdSalesFinalGenerateGuard.tryEnter("bob")) {
            assertEquals("bob", ModelProdSalesFinalGenerateGuard.holder());
        }
        assertFalse(ModelProdSalesFinalGenerateGuard.isHeld());
    }

    @Test
    void concurrentTryEnterOnlyOneWins() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicReference<Exception> secondError = new AtomicReference<>();

        Thread first = new Thread(() -> {
            try (AutoCloseable ignored = ModelProdSalesFinalGenerateGuard.tryEnter("u1")) {
                started.countDown();
                release.await(5, TimeUnit.SECONDS);
            } catch (Exception e) {
                secondError.compareAndSet(null, e);
            }
        });
        Thread second = new Thread(() -> {
            try {
                started.await(5, TimeUnit.SECONDS);
                ModelProdSalesFinalGenerateGuard.tryEnter("u2").close();
            } catch (Exception e) {
                secondError.set(e);
            }
        });

        first.start();
        second.start();
        assertTrue(started.await(5, TimeUnit.SECONDS));
        second.join(5000);
        release.countDown();
        first.join(5000);

        assertTrue(secondError.get() instanceof IllegalStateException, String.valueOf(secondError.get()));
        assertFalse(ModelProdSalesFinalGenerateGuard.isHeld());
    }
}
