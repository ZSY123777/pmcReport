package com.pva.bottleneck;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BnProdPlanOriginalStoreTest {

    @Test
    void sameOriginalNameDifferentUsersDoNotCollideAndOneFilePerUser() throws Exception {
        String u1 = "probeA_" + System.nanoTime();
        String u2 = "probeB_" + System.nanoTime();
        try {
            BnProdPlanOriginalStore.save(u1, "one".getBytes(StandardCharsets.UTF_8), "瓶颈汇总.xlsx");
            BnProdPlanOriginalStore.save(u2, "two".getBytes(StandardCharsets.UTF_8), "瓶颈汇总.xlsx");

            Path f1 = BnProdPlanOriginalStore.file(u1);
            Path f2 = BnProdPlanOriginalStore.file(u2);
            assertNotNull(f1);
            assertNotNull(f2);
            assertNotEquals(f1.getParent(), f2.getParent());
            assertEquals("one", new String(Files.readAllBytes(f1), StandardCharsets.UTF_8));
            assertEquals("two", new String(Files.readAllBytes(f2), StandardCharsets.UTF_8));
            assertTrue(f1.getFileName().toString().startsWith(u1 + "_"));
            assertTrue(f2.getFileName().toString().startsWith(u2 + "_"));

            BnProdPlanOriginalStore.save(u1, "one-new".getBytes(StandardCharsets.UTF_8), "瓶颈汇总.xlsx");
            Path latest1 = BnProdPlanOriginalStore.file(u1);
            assertNotNull(latest1);
            assertEquals("one-new", new String(Files.readAllBytes(latest1), StandardCharsets.UTF_8));
            assertEquals(1, workbookCount(latest1.getParent()));
            assertEquals(1, workbookCount(f2.getParent()));
        } finally {
            deleteProbeDirs(u1);
            deleteProbeDirs(u2);
        }
    }

    private static int workbookCount(Path dir) throws Exception {
        int n = 0;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path p : stream) {
                String name = p.getFileName().toString().toLowerCase();
                if (Files.isRegularFile(p) && (name.endsWith(".xlsx") || name.endsWith(".xls"))) {
                    n++;
                }
            }
        }
        return n;
    }

    private static void deleteProbeDirs(String userPrefix) throws Exception {
        Path root = Paths.get("./data/bottleneck-upload").toAbsolutePath().normalize();
        if (!Files.isDirectory(root)) {
            return;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(root)) {
            for (Path dir : stream) {
                if (!Files.isDirectory(dir)
                        || !dir.getFileName().toString().startsWith(userPrefix + "_")) {
                    continue;
                }
                Files.walk(dir).sorted(Comparator.reverseOrder()).forEach(p -> {
                    try {
                        Files.deleteIfExists(p);
                    } catch (Exception ignored) {
                        // ignore
                    }
                });
            }
        }
    }
}