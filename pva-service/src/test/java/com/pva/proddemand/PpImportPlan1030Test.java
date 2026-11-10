package com.pva.proddemand;

import com.pva.excel.PvaExcelBytes;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.InputStream;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** 手工：把下载的 2026投产需求计划10.30.xlsx 按当天版本导入 admin。 */
@SpringBootTest
@Disabled("手工导入 Downloads/2026投产需求计划10.30.xlsx")
class PpImportPlan1030Test {

    private static final Path SRC = Path.of("target", "plan-1030.xlsx");

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private PpUploadTemplateStore templateStore;

    @Test
    @Timeout(value = 20, unit = TimeUnit.MINUTES)
    void importAdmin() throws Exception {
        Map<String, Object> imp;
        try (InputStream in = PvaExcelBytes.openExcelStream(SRC)) {
            imp = new PpProdDemandImporter(jdbcTemplate).importWorkbook(in, "admin");
        }
        String version = String.valueOf(imp.get("versionNo"));
        templateStore.save(SRC.toFile(), "admin", version);
        System.out.println("IMPORT " + imp);
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT TOP 12 LEFT(ProjectName,28) AS ProjectName, Item, "
                        + "CONVERT(varchar(10), PeriodDate, 23) AS D, CAST(QtyValue AS varchar(24)) AS Qty "
                        + "FROM dbo.PP_ProdDetail WHERE UploadUser='admin' AND VersionNo=? "
                        + "AND QtyValue IS NOT NULL AND QtyValue <> FLOOR(QtyValue) "
                        + "ORDER BY ABS(QtyValue - FLOOR(QtyValue)) DESC",
                version);
        System.out.println("decimal rows shown " + rows.size());
        for (Map<String, Object> r : rows) {
            System.out.println(r.get("D") + " " + r.get("Qty") + " " + r.get("Item") + " " + r.get("ProjectName"));
        }
        Integer n = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM dbo.PP_ProdDetail WHERE UploadUser='admin' AND VersionNo=? "
                        + "AND QtyValue IS NOT NULL AND QtyValue <> FLOOR(QtyValue)",
                Integer.class, version);
        System.out.println("decimal qty count=" + n);
    }
}
