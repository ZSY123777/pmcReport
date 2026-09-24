package com.pva.bottleneck;

import com.pva.excel.PvaExcelBytes;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 用用户导出的 xlsx 写入真实库后，校验投产计划 1 月已拆周且拆月前置（投产）可通过。
 * 需 dev 数据源；大文件导入约 1～5 分钟。
 */
@SpringBootTest
class BnUserExportImportLiveTest {

    private static final Path USER_EXPORT = Path.of("target", "user-export-test.xlsx");
    private static final String USER = "admin";

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @Timeout(value = 15, unit = TimeUnit.MINUTES)
    void importUserExport_prodPlanJanReadyForSplit() throws Exception {
        assumeTrue(Files.isRegularFile(USER_EXPORT), "missing " + USER_EXPORT);
        byte[] bytes = PvaExcelBytes.loadExcelBytes(USER_EXPORT);
        new BottleneckDetailImporter(jdbcTemplate).importWorkbook(bytes, USER);

        List<String> periods = prodPlanPeriods(USER);
        System.out.println("prod-plan periods after import (" + periods.size() + "):");
        periods.forEach(p -> System.out.println("  " + p));

        List<String> janWeeks = BnMonthWeekSplitter.weekLabelsForMonth("1月-27");
        for (String week : janWeeks) {
            boolean found = periods.stream().anyMatch(p -> BnPeriodUtil.rangeLabelsMatch(p, week));
            assertTrue(found, "missing jan week column in DB: " + week);
        }
        boolean hasJanMonth = periods.stream().anyMatch(p -> {
            if (!BnPeriodUtil.isMonthLabel(p)) {
                return false;
            }
            return BnPeriodUtil.parseStoredMonthLabel(p).equals(
                    BnPeriodUtil.parseStoredMonthLabel("1月-27"));
        });
        assertFalse(hasJanMonth, "prod plan still has 1月-27 month column: " + periods);

        BnSplitMonthService split = new BnSplitMonthService(jdbcTemplate);
        try {
            split.assertReadyToSplitMonth(USER, "1月-27");
            System.out.println("assertReadyToSplitMonth(1月-27): OK");
        } catch (IllegalArgumentException ex) {
            String msg = ex.getMessage();
            System.out.println("assertReadyToSplitMonth: " + msg);
            assertFalse(
                    msg != null && msg.contains("未拆分投产计划"),
                    "prod plan should pass after user export import: " + msg);
        }
    }

    private List<String> prodPlanPeriods(String uploadUser) {
        String alias = "t";
        String sql = "SELECT DISTINCT " + alias + ".PeriodLabel, " + alias + ".PeriodColNo FROM dbo.BN_ProdPlan "
                + alias + " WHERE " + alias + ".UploadUser=?"
                + " AND " + alias + ".PeriodLabel IS NOT NULL AND LTRIM(RTRIM(" + alias + ".PeriodLabel))<>''"
                + " AND " + alias + ".PeriodColNo IS NOT NULL AND " + alias + ".PeriodColNo > 0"
                + BnUserDataScope.activeBatchFilterAliased(jdbcTemplate, alias)
                + " ORDER BY " + alias + ".PeriodColNo, " + alias + ".PeriodLabel";
        List<String> rows = BnImportBatch.isEnabled(jdbcTemplate)
                ? jdbcTemplate.queryForList(sql, String.class, uploadUser, uploadUser)
                : jdbcTemplate.queryForList(sql, String.class, uploadUser);
        assertNotNull(rows);
        return rows.stream().map(BnPeriodUtil::canonicalPeriodLabel).toList();
    }
}
