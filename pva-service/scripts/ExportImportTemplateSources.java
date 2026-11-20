import com.pva.bottleneck.DemandSummaryExporter;
import com.pva.bottleneck.BottleneckStyledExporter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * 一次性：从库导出瓶颈 / RD需求汇总，供 trim-import-template.py 剪裁。
 * 用法（在 pva-service 目录）:
 * mvn -q -DskipTests dependency:build-classpath -Dmdep.outputFile=target/cp.txt
 * javac ... && java -cp target/classes;target/cp.txt ExportImportTemplateSources outDir [uploadUser]
 */
public class ExportImportTemplateSources {

    public static void main(String[] args) throws Exception {
        Path outDir = Path.of(args.length > 0 ? args[0] : "target/template-src");
        Files.createDirectories(outDir);

        DriverManagerDataSource ds = new DriverManagerDataSource();
        ds.setDriverClassName("com.microsoft.sqlserver.jdbc.SQLServerDriver");
        ds.setUrl("jdbc:sqlserver://10.168.0.104:1433;databaseName=ProjMTR;encrypt=false;trustServerCertificate=true;socketTimeout=3600000");
        ds.setUsername("ProjmtrUser");
        ds.setPassword("ProjmtrUser2025");
        JdbcTemplate jdbc = new JdbcTemplate(ds);

        String user = args.length > 1 ? args[1] : null;
        if (user == null || user.isEmpty()) {
            List<Map<String, Object>> rows = jdbc.queryForList(
                    "SELECT TOP 1 UploadUser, COUNT(1) c FROM dbo.BN_ProdPlan "
                            + "WHERE UploadUser IS NOT NULL AND LTRIM(RTRIM(UploadUser))<>'' "
                            + "GROUP BY UploadUser ORDER BY COUNT(1) DESC");
            if (rows.isEmpty()) {
                throw new IllegalStateException("BN_ProdPlan 无数据，无法导出瓶颈模板源");
            }
            user = String.valueOf(rows.get(0).get("UploadUser")).trim();
            System.out.println("using UploadUser=" + user + " rows=" + rows.get(0).get("c"));
        }

        System.out.println("export RD demand summary...");
        byte[] rd = new DemandSummaryExporter(jdbc).export();
        Path rdPath = outDir.resolve("rd-demand-export-src.xlsx");
        Files.write(rdPath, rd);
        System.out.println("wrote " + rdPath + " bytes=" + rd.length);

        System.out.println("export bottleneck styled for " + user + " ...");
        byte[] bn = new BottleneckStyledExporter(jdbc).export(user);
        Path bnPath = outDir.resolve("bn-export-src.xlsx");
        Files.write(bnPath, bn);
        System.out.println("wrote " + bnPath + " bytes=" + bn.length);
    }
}
