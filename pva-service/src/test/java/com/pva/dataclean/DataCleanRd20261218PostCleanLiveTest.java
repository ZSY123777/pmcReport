package com.pva.dataclean;

import com.pva.bottleneck.BnAltGroupScope;
import com.pva.bottleneck.BnDemandSummaryValues;
import com.pva.excel.PvaExcelBytes;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 用 Downloads 里的 {@code RD物料总需求--20261218.xlsx} 走一遍：清洗 → 后台同步（大替代组 + RD需求汇总）。
 */
@SpringBootTest
class DataCleanRd20261218PostCleanLiveTest {

    static final Path SRC = Path.of("C:/Users/eva.zhan/Downloads/RD物料总需求--20261218.xlsx");

    static boolean filePresent() {
        return Files.isRegularFile(SRC);
    }

    @Autowired
    private DataCleanXlsxService cleanService;

    @Autowired
    private DataCleanAltGroupSyncService altGroupSyncService;

    @Autowired
    private DataCleanDemandSummarySyncService demandSummarySyncService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @EnabledIf("filePresent")
    @Timeout(7200)
    void cleanThenPostSyncFromDownloads() throws Exception {
        assertTrue(DataCleanRdDemandWorkbook.isRdDemandFileName(SRC.getFileName().toString()));

        Path clean = Path.of("target/rd-20261218-cleaned.xlsx");
        int formulaCellsConverted = -1;
        if (Files.isRegularFile(clean) && Files.size(clean) > 1024 * 1024) {
            System.out.println("reuse existing cleaned file: " + clean.toAbsolutePath());
        } else {
            Path plain = Path.of("target/rd-20261218-plain.xlsx");
            Files.copy(SRC, plain, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            PvaExcelBytes.ensurePlainXlsxOnDisk(plain);
            Files.deleteIfExists(clean);
            DataCleanXlsxService.Result cleaned = cleanService.cleanToFile(plain, clean);
            formulaCellsConverted = cleaned.stats.formulaCells;
            assertTrue(Files.size(clean) > 1024 * 1024, "cleaned size");
        }

        String name = SRC.getFileName().toString();
        int altImported = altGroupSyncService.syncFromFile(clean, "e2e-20261218", name);
        int demandImported = demandSummarySyncService.syncFromFile(clean, "e2e-20261218", name);

        Integer altTotal = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM dbo.BN_AltGroup WHERE UploadUser=?",
                Integer.class, BnAltGroupScope.GLOBAL_UPLOAD_USER);
        Integer demandTotal = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM dbo.BN_DemandSummary", Integer.class);

        List<Map<String, Object>> groups = jdbcTemplate.queryForList(
                "SELECT TOP 5 PeriodGroup, COUNT(1) cnt FROM dbo.BN_DemandSummary_Column "
                        + "GROUP BY PeriodGroup ORDER BY PeriodGroup");

        System.out.println("=== RD post-clean E2E ===");
        System.out.println("clean formulas converted: " + formulaCellsConverted);
        System.out.println("alt import rows: " + altImported + ", BN_AltGroup total: " + altTotal);
        System.out.println("demand import rows: " + demandImported + ", BN_DemandSummary total: " + demandTotal);
        System.out.println("BN_DemandSummary_Column groups: " + groups);

        assertTrue(altImported > 0 || (altTotal != null && altTotal > 0),
                "expected BN_AltGroup rows from 大替代组 sheet");
        assertTrue(demandImported > 0 || (demandTotal != null && demandTotal > 0),
                "expected BN_DemandSummary rows from BOM清单&需求-DP");

        boolean hasOptical = false;
        boolean hasBn = false;
        for (Map<String, Object> g : groups) {
            String pg = String.valueOf(g.get("PeriodGroup"));
            if (BnDemandSummaryValues.GROUP_OPTICAL_DP.equals(pg)) {
                hasOptical = true;
            }
            if (BnDemandSummaryValues.GROUP_BN_ALLOC.equals(pg)) {
                hasBn = true;
            }
        }
        assertTrue(hasOptical, "column meta should include 光学投产-DP");
        assertTrue(hasBn, "column meta should include 瓶颈分配-物料");
        assertNotNull(demandTotal);
    }
}