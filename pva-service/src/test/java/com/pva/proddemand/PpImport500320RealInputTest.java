package com.pva.proddemand;

import com.pva.excel.PvaExcelBytes;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

@SpringBootTest
class PpImport500320RealInputTest {

    private static final Path XLSX = Path.of("d:", "new", "pmcReport", "budget", "tools", "test20261022.xlsx");
    private static final String USER = "pp-import-500320-test";
    private static final String VERSION = "202610W4";

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void fuHaiFeiOpticalRealInputFutureWeeksEmpty() throws Exception {
        assumeTrue(XLSX.toFile().isFile(), "copy 测试20261022.xlsx to budget/tools/test20261022.xlsx");

        jdbc.update("DELETE FROM dbo.PP_ProdDetail WHERE UploadUser=? AND VersionNo=?", USER, VERSION);
        jdbc.update("DELETE FROM dbo.PP_Yield WHERE UploadUser=? AND VersionNo=?", USER, VERSION);
        jdbc.update("DELETE FROM dbo.PP_BetaRamp WHERE UploadUser=? AND VersionNo=?", USER, VERSION);

        try (InputStream in = PvaExcelBytes.openExcelStream(XLSX)) {
            new PpProdDemandImporter(jdbc).importWorkbook(in, USER, VERSION);
        }

        List<Map<String, Object>> future = jdbc.queryForList(
                "SELECT PeriodDate, QtyValue, PeriodColNo, RowNo FROM dbo.PP_ProdDetail "
                        + "WHERE UploadUser=? AND VersionNo=? AND ProjectCode=N'500320-6' AND Item=N'Real Input' "
                        + "AND ProcessStage LIKE N'%光学%' AND PeriodDate >= '2027-01-01' ORDER BY PeriodDate",
                USER, VERSION);

        System.out.println("500320-6 optical RI future rows: " + future.size());
        future.forEach(System.out::println);

        assertTrue(future.isEmpty(),
                "future Real Input must not be imported when Excel cells are blank; got " + future.size());

        List<Map<String, Object>> past = jdbc.queryForList(
                "SELECT PeriodDate, QtyValue FROM dbo.PP_ProdDetail "
                        + "WHERE UploadUser=? AND VersionNo=? AND ProjectCode=N'500320-6' AND Item=N'Real Input' "
                        + "AND ProcessStage LIKE N'%光学%' AND PeriodDate < '2026-11-01' AND QtyValue IS NOT NULL "
                        + "ORDER BY PeriodDate",
                USER, VERSION);
        System.out.println("past RI with qty: " + past);
        assertEquals(4, past.size(), "expect 4 past Real Input values from row 5");
    }
}
