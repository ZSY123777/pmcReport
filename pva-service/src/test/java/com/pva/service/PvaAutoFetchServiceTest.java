package com.pva.service;

import com.pva.config.PvaAutoFetchProperties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Instant;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PvaAutoFetchServiceTest {

    @TempDir
    Path tempDir;

    @Test
    void globMatchesRdDemandSummary() {
        Pattern pattern = PvaAutoFetchService.globToRegex("RD需求汇总*.xlsx");
        assertTrue(pattern.matcher("RD需求汇总 26.9.07.xlsx").matches());
        assertTrue(pattern.matcher("RD需求汇总26.8.31.xlsx").matches());
    }

    @Test
    void findLatestMatchPicksNewestFile(@TempDir Path dir) throws Exception {
        Path older = dir.resolve("RD需求汇总 26.8.31.xlsx");
        Path newer = dir.resolve("RD需求汇总 26.9.07.xlsx");
        Files.write(older, new byte[] {1});
        Files.write(newer, new byte[] {2});
        Files.setLastModifiedTime(older, FileTime.from(Instant.now().minusSeconds(120)));
        Files.setLastModifiedTime(newer, FileTime.from(Instant.now()));

        Path picked = PvaAutoFetchService.findLatestMatch(dir, "RD需求汇总*.xlsx", Collections.emptyList());
        assertEquals("RD需求汇总 26.9.07.xlsx", picked.getFileName().toString());
    }

    @Test
    void findLatestMatchSkipsDpVariant(@TempDir Path dir) throws Exception {
        Path normal = dir.resolve("RD需求汇总 26.9.07.xlsx");
        Path dpNewer = dir.resolve("RD需求汇总 26.9.07- DP.xlsx");
        Files.write(normal, new byte[] {1});
        Files.write(dpNewer, new byte[] {2});
        Files.setLastModifiedTime(normal, FileTime.from(Instant.now().minusSeconds(120)));
        Files.setLastModifiedTime(dpNewer, FileTime.from(Instant.now()));

        Path picked = PvaAutoFetchService.findLatestMatch(
                dir,
                "RD需求汇总*.xlsx",
                Arrays.asList("*- DP*.xlsx", "*-DP*.xlsx", "* DP*.xlsx"));
        assertEquals("RD需求汇总 26.9.07.xlsx", picked.getFileName().toString());
    }

    @Test
    void watchDirCandidatesPreferConfiguredThenLinuxMount() {
        PvaAutoFetchProperties.Source source = new PvaAutoFetchProperties.Source();
        source.setWatchDir("\\\\sznas01\\MFGOA\\PMC\\PMC（物控组&RD物料组)");
        source.setEnvDirKey("PVA_AUTO_FETCH_BOM_WATCH_DIR");
        List<String> candidates = PvaAutoFetchService.watchDirCandidates(source);
        assertTrue(candidates.get(0).contains("sznas01"));
        if (!System.getProperty("os.name", "").toLowerCase().contains("win")) {
            assertTrue(candidates.contains("/mnt/pmc_rd"));
        }
    }
}
