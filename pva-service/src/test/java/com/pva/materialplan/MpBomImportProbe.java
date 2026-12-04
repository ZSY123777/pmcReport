package com.pva.materialplan;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.io.File;

/**
 * 用真实库导入 BOM 页 xlsx（单页另存文件），走 MpBomExcelImportService 的生产代码。
 * 用法：mvn exec:java -Dexec.mainClass=com.pva.materialplan.MpBomImportProbe \
 *        -Dexec.args="文件路径 上传人 [preview]"
 */
public final class MpBomImportProbe {

    private MpBomImportProbe() {
    }

    public static void main(String[] args) throws Exception {
        String path = args.length > 0 ? args[0] : "D:\\new\\pmcReport\\_bom_only.xlsx";
        String user = args.length > 1 ? args[1] : "admin";
        boolean preview = args.length > 2 && "preview".equalsIgnoreCase(args[2]);

        File f = new File(path);
        System.out.println("file=" + f.getAbsolutePath() + " exists=" + f.exists()
                + " sizeMB=" + (f.length() / 1024 / 1024));

        DriverManagerDataSource ds = new DriverManagerDataSource();
        ds.setDriverClassName("com.microsoft.sqlserver.jdbc.SQLServerDriver");
        ds.setUrl("jdbc:sqlserver://10.168.0.104:1433;databaseName=ProjMTR;encrypt=false;"
                + "trustServerCertificate=true;socketTimeout=3600000;socketKeepAlive=true;"
                + "loginTimeout=30;useBulkCopyForBatchInsert=true;responseBuffering=full");
        ds.setUsername("ProjmtrUser");
        ds.setPassword("ProjmtrUser2025");
        JdbcTemplate jdbc = new JdbcTemplate(ds);

        MpMaintainService maintain = new MpMaintainService(jdbc);
        MpBomExcelImportService svc = new MpBomExcelImportService(maintain);

        java.nio.file.Path tmp = java.nio.file.Files.createTempFile("bomimport-", ".xlsx");
        java.nio.file.Files.copy(f.toPath(), tmp, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        try {
            org.springframework.mock.web.MockMultipartFile mp =
                    new org.springframework.mock.web.MockMultipartFile(
                            "file", f.getName(),
                            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                            java.nio.file.Files.readAllBytes(tmp));
            long t0 = System.currentTimeMillis();
            java.util.Map<String, Object> out = svc.importExcel(mp, user, preview, null);
            System.out.println("--- result (" + (System.currentTimeMillis() - t0) + " ms) ---");
            for (java.util.Map.Entry<String, Object> e : out.entrySet()) {
                System.out.println(e.getKey() + "=" + e.getValue());
            }
        } finally {
            java.nio.file.Files.deleteIfExists(tmp);
        }
        System.out.println("DONE");
    }
}
