package com.pva.proddemand;

import com.pva.service.PvaProdDemandPlanService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** 用户 Downloads 里的个人导出 xlsx 走 submit-import 回归。 */
@SpringBootTest
class PpUserSubmitFileLiveTest {

    private static final Path USER_FILE = Path.of("target", "user-submit-test.xlsx");

    @Autowired
    private PvaProdDemandPlanService planService;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void userPcExportSubmitImport() throws Exception {
        assumeTrue(Files.isRegularFile(USER_FILE), "missing " + USER_FILE);
        Map<String, Object> pc = jdbc.queryForList(
                "SELECT TOP 1 PC FROM dbo.PP_ProdDetail WHERE VersionNo='202610W4' "
                        + "AND PC IS NOT NULL AND LTRIM(RTRIM(PC))<>N'' ORDER BY UploadTime DESC")
                .stream().findFirst().orElse(null);
        assumeTrue(pc != null, "no PC row for 202610W4");
        String viewer = String.valueOf(pc.get("PC")).trim();
        byte[] bytes = Files.readAllBytes(USER_FILE);
        MockMultipartFile file = new MockMultipartFile("file", USER_FILE.getFileName().toString(),
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bytes);
        assertDoesNotThrow(() -> {
            Map<String, Object> out = planService.submitImportExcel(viewer, "202610W4", file);
            System.out.println("submit-import ok: " + out);
        });
    }
}
