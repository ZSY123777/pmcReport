package com.pva.proddemand;

import com.pva.excel.PvaExcelBytes;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * 一次性：D:\投产计划 下「2026投产需求计划*.xlsx」按文件名日期写入对应 VersionNo（与 {@link PpUploadVersion} 一致）。
 * 运行：mvn -DskipTests=false -Dtest=PpBulkFolderImportOnce -Dpp.import.dir=D:\投产计划 test
 * UploadUser 见 data/pp-bulk-upload-user.txt（默认 admin）。加 -Dpp.import.purgeAll=false 可跳过清库。
 */
@SpringBootTest
class PpBulkFolderImportOnce {

    private static final Pattern FILE_DATE = Pattern.compile("(\\d{1,2})\\.(\\d{1,2})\\.xlsx$", Pattern.CASE_INSENSITIVE);

    @Autowired
    private JdbcTemplate jdbcTemplate;
    @Autowired
    private PpUploadTemplateStore templateStore;
    @Autowired
    private PpBundledTemplate bundledTemplate;

    @Test
    @Timeout(value = 45, unit = java.util.concurrent.TimeUnit.MINUTES)
    void importFolderByFilenameVersion() throws Exception {
        String dirProp = System.getProperty("pp.import.dir", "D:\\投产计划").trim();
        String uploadUser = resolveUploadUser();
        Path dir = Path.of(dirProp);
        assumeTrue(Files.isDirectory(dir), "missing folder: " + dir);

        List<Path> files = new ArrayList<>();
        try (java.util.stream.Stream<Path> stream = Files.list(dir)) {
            stream.filter(p -> {
                String n = p.getFileName().toString();
                return n.startsWith("2026投产需求计划") && n.toLowerCase().endsWith(".xlsx");
            }).forEach(files::add);
        }
        files.sort(Comparator.comparingLong(PpBulkFolderImportOnce::versionSortKey));

        assumeTrue(!files.isEmpty(), "no matching xlsx in " + dir);

        if (!"false".equalsIgnoreCase(System.getProperty("pp.import.purgeAll", "true").trim())) {
            purgeAllProdDemandVersions();
            purgeStoredTemplates();
        }

        PpProdDemandImporter importer = new PpProdDemandImporter(jdbcTemplate);
        for (Path xlsx : files) {
            String versionNo = versionFromFileName(xlsx.getFileName().toString());
            System.out.println("IMPORT " + xlsx.getFileName() + " -> " + versionNo + " user=" + uploadUser);
            Map<String, Object> result;
            try (InputStream in = PvaExcelBytes.openExcelStream(xlsx)) {
                result = importer.importWorkbook(in, uploadUser, versionNo);
            }
            assertTrue(versionNo.equals(String.valueOf(result.get("versionNo"))));
            templateStore.save(xlsx.toFile(), uploadUser, versionNo);
            try {
                templateStore.trimStoredTemplate(uploadUser, versionNo, jdbcTemplate);
            } catch (Exception trimEx) {
                System.out.println("  TRIM skip " + versionNo + ": " + trimEx.getMessage());
            }
            System.out.println("  PP_ProdDetail=" + result.get("PP_ProdDetail")
                    + " PP_Yield=" + result.get("PP_Yield"));
        }
        System.out.println("DONE " + files.size() + " file(s)");
    }

    static String versionFromFileName(String fileName) {
        Matcher m = FILE_DATE.matcher(fileName.replace(" ", ""));
        if (!m.find()) {
            throw new IllegalArgumentException("无法从文件名解析月.日：" + fileName);
        }
        int month = Integer.parseInt(m.group(1));
        int day = Integer.parseInt(m.group(2));
        return PpUploadVersion.from(LocalDateTime.of(2026, month, day, 12, 0));
    }

    static long versionSortKey(Path p) {
        try {
            return PpUploadVersion.sortKey(versionFromFileName(p.getFileName().toString()));
        } catch (RuntimeException e) {
            return Long.MAX_VALUE;
        }
    }

    private void purgeAllProdDemandVersions() {
        int detail = jdbcTemplate.update("DELETE FROM dbo.PP_ProdDetail");
        int yield = jdbcTemplate.update("DELETE FROM dbo.PP_Yield");
        int beta = jdbcTemplate.update("DELETE FROM dbo.PP_BetaRamp");
        System.out.println("PURGE all VersionNo: PP_ProdDetail=" + detail + " PP_Yield=" + yield
                + " PP_BetaRamp=" + beta);
    }

    private void purgeStoredTemplates() throws Exception {
        Path root = Path.of("data", "pp-upload");
        if (!Files.isDirectory(root)) {
            return;
        }
        try (java.util.stream.Stream<Path> walk = Files.walk(root)) {
            walk.sorted(Comparator.reverseOrder()).forEach(p -> {
                try {
                    Files.deleteIfExists(p);
                } catch (Exception ignored) {
                    // best effort
                }
            });
        }
        Files.createDirectories(root);
        System.out.println("PURGE template cache: " + root.toAbsolutePath());
    }

    private static String resolveUploadUser() throws Exception {
        Path userFile = Path.of("data/pp-bulk-upload-user.txt");
        if (Files.isRegularFile(userFile)) {
            String fromFile = Files.readString(userFile, java.nio.charset.StandardCharsets.UTF_8)
                    .replace("\uFEFF", "").trim();
            if (!fromFile.isEmpty()) {
                return fromFile;
            }
        }
        String prop = System.getProperty("pp.upload.user", "").trim();
        if (!prop.isEmpty() && !prop.contains("?")) {
            return prop;
        }
        return "admin";
    }
}
