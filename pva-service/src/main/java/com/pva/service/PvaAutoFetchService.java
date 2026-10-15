package com.pva.service;

import com.pva.config.PvaAutoFetchProperties;
import com.pva.dto.ImportResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.FileTime;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.locks.ReentrantLock;
import java.util.Locale;
import java.util.regex.Pattern;

@Service
public class PvaAutoFetchService {

    private static final Logger log = LoggerFactory.getLogger(PvaAutoFetchService.class);
    private static final int HISTORY_LIMIT = 50;
    /** Linux 上 sznas 共享常见挂载点，与 Windows UNC PMC（物控组&RD物料组) 等价 */
    private static final String LINUX_PMC_MOUNT = "/mnt/pmc_rd";

    private final PvaAutoFetchProperties properties;
    private final PvaImportService importService;
    private final JdbcTemplate jdbcTemplate;
    private final ReentrantLock runLock = new ReentrantLock();

    public PvaAutoFetchService(PvaAutoFetchProperties properties,
                             PvaImportService importService,
                             JdbcTemplate jdbcTemplate) {
        this.properties = properties;
        this.importService = importService;
        this.jdbcTemplate = jdbcTemplate;
        ensureLogTable();
    }

    public Map<String, Object> status() {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("enabled", properties.isEnabled());
        out.put("defaultCron", properties.getCron());
        out.put("defaultTriggerUser", properties.getDefaultTriggerUser());
        List<Map<String, Object>> sources = new ArrayList<Map<String, Object>>();
        for (Map.Entry<String, PvaAutoFetchProperties.Source> entry : properties.getSources().entrySet()) {
            sources.add(buildSourceStatus(entry.getKey(), entry.getValue()));
        }
        out.put("sources", sources);
        return out;
    }

    public List<Map<String, Object>> history(String sourceKey, int limit) {
        int capped = Math.min(Math.max(limit, 1), HISTORY_LIMIT);
        ensureLogTable();
        String sql = "SELECT TOP (?) SourceKey, TriggerType, TriggerUser, FileName, FilePath, FileModifiedAt, "
                + "Status, Message, InsertedRows, VersionNo, StartedAt, FinishedAt, ElapsedMs "
                + "FROM dbo.PVA_AutoFetchLog "
                + (sourceKey == null || sourceKey.trim().isEmpty()
                ? "ORDER BY Id DESC"
                : "WHERE SourceKey = ? ORDER BY Id DESC");
        if (sourceKey == null || sourceKey.trim().isEmpty()) {
            return jdbcTemplate.queryForList(sql, capped);
        }
        return jdbcTemplate.queryForList(sql, capped, sourceKey.trim());
    }

    public Map<String, Object> runManual(String sourceKey, String triggerUser) {
        return runOne(sourceKey, "manual", resolveTriggerUser(triggerUser, false));
    }

    public List<Map<String, Object>> runScheduledAll() {
        List<Map<String, Object>> results = new ArrayList<Map<String, Object>>();
        if (!properties.isEnabled()) {
            return results;
        }
        for (String key : properties.getSources().keySet()) {
            PvaAutoFetchProperties.Source source = properties.getSources().get(key);
            if (source == null || !source.isEnabled()) {
                continue;
            }
            try {
                results.add(runOne(key, "scheduled", resolveTriggerUser(null, true)));
            } catch (Exception ex) {
                log.warn("auto-fetch scheduled failed source={}: {}", key, ex.getMessage());
                Map<String, Object> failed = new LinkedHashMap<String, Object>();
                failed.put("sourceKey", key);
                failed.put("status", "FAILED");
                failed.put("message", ex.getMessage());
                results.add(failed);
            }
        }
        return results;
    }

    private String resolveTriggerUser(String triggerUser, boolean scheduled) {
        if (scheduled) {
            return defaultTriggerUser();
        }
        if (triggerUser != null && !triggerUser.trim().isEmpty()) {
            return triggerUser.trim();
        }
        return defaultTriggerUser();
    }

    private String defaultTriggerUser() {
        String configured = properties.getDefaultTriggerUser();
        return configured == null || configured.trim().isEmpty() ? "admin" : configured.trim();
    }

    private Map<String, Object> runOne(String sourceKey, String triggerType, String triggerUser) {
        if (!runLock.tryLock()) {
            throw new IllegalStateException("已有自动抓取任务正在执行，请稍后再试");
        }
        long started = System.currentTimeMillis();
        Path picked = null;
        FileTime modified = null;
        try {
            PvaAutoFetchProperties.Source source = requireSource(sourceKey);
            Path watchDir = resolveWatchDir(source);
            picked = findLatestMatch(watchDir, source.getFilePattern(), source.getExcludeFilePatterns());
            String fileName = picked.getFileName().toString();
            modified = readModified(picked);
            Map<String, Object> result = new LinkedHashMap<String, Object>();
            result.put("sourceKey", sourceKey);
            result.put("triggerType", triggerType);
            result.put("triggerUser", triggerUser);
            result.put("watchDir", watchDir.toString());
            result.put("fileName", fileName);
            result.put("filePath", picked.toString());
            result.put("fileModifiedAt", modified == null ? null : modified.toInstant().toString());
            if (isUnchanged(sourceKey, picked, modified)) {
                result.put("status", "SKIPPED");
                result.put("message", "文件未变化，跳过导入");
                writeLog(sourceKey, triggerType, triggerUser, picked, modified, "SKIPPED",
                        result.get("message").toString(), 0, null, started, System.currentTimeMillis());
                return result;
            }
            ImportResult imported = importService.importExcelFromPath(source.getTableKey(), picked);
            result.put("status", "SUCCESS");
            result.put("message", "导入成功");
            result.put("insertedRows", imported.getInsertedRows());
            result.put("deletedRows", imported.getDeletedRows());
            result.put("versionNo", imported.getVersionNo());
            result.put("elapsedMs", imported.getElapsedMs());
            writeLog(sourceKey, triggerType, triggerUser, picked, modified, "SUCCESS",
                    "导入 " + imported.getInsertedRows() + " 行",
                    imported.getInsertedRows(), imported.getVersionNo(), started, System.currentTimeMillis());
            return result;
        } catch (IOException ex) {
            throw new IllegalStateException(ex.getMessage(), ex);
        } catch (Exception ex) {
            if (picked != null) {
                writeLog(sourceKey, triggerType, triggerUser, picked, modified, "FAILED", ex.getMessage(),
                        0, null, started, System.currentTimeMillis());
            }
            throw new IllegalStateException(ex.getMessage(), ex);
        } finally {
            runLock.unlock();
        }
    }

    private PvaAutoFetchProperties.Source requireSource(String sourceKey) {
        if (sourceKey == null || sourceKey.trim().isEmpty()) {
            throw new IllegalArgumentException("请指定 sourceKey");
        }
        PvaAutoFetchProperties.Source source = properties.getSources().get(sourceKey.trim());
        if (source == null) {
            throw new IllegalArgumentException("未知自动抓取源: " + sourceKey);
        }
        if (!source.isEnabled()) {
            throw new IllegalStateException(source.getLabel() + " 自动抓取已禁用");
        }
        if (source.getTableKey() == null || source.getTableKey().trim().isEmpty()) {
            throw new IllegalStateException("未配置 tableKey: " + sourceKey);
        }
        return source;
    }

    private Map<String, Object> buildSourceStatus(String sourceKey, PvaAutoFetchProperties.Source source) {
        Map<String, Object> item = new LinkedHashMap<String, Object>();
        item.put("sourceKey", sourceKey);
        item.put("enabled", source.isEnabled());
        item.put("tableKey", source.getTableKey());
        item.put("label", source.getLabel());
        item.put("watchDir", source.getWatchDir());
        item.put("resolvedWatchDir", resolveWatchDirSafe(source));
        item.put("filePattern", source.getFilePattern());
        item.put("excludeFilePatterns", source.getExcludeFilePatterns());
        item.put("cron", source.getCron() == null || source.getCron().trim().isEmpty()
                ? properties.getCron() : source.getCron());
        item.put("envDirKey", source.getEnvDirKey());
        Map<String, Object> last = loadLastLog(sourceKey);
        item.put("lastRun", last);
        try {
            Path dir = resolveWatchDir(source);
            Path latest = findLatestMatch(dir, source.getFilePattern(), source.getExcludeFilePatterns());
            item.put("latestFile", latest.getFileName().toString());
            FileTime modified = readModified(latest);
            item.put("latestModifiedAt", modified == null ? null : modified.toInstant().toString());
        } catch (Exception ex) {
            item.put("latestFile", null);
            item.put("dirError", ex.getMessage());
        }
        return item;
    }

    private String resolveWatchDirSafe(PvaAutoFetchProperties.Source source) {
        try {
            return resolveWatchDir(source).toString();
        } catch (Exception ex) {
            return null;
        }
    }

    private Path resolveWatchDir(PvaAutoFetchProperties.Source source) {
        List<String> candidates = watchDirCandidates(source);
        IOException lastIo = null;
        for (String raw : candidates) {
            Path path = Paths.get(raw);
            if (Files.isDirectory(path)) {
                if (candidates.indexOf(raw) > 0) {
                    log.info("BOM auto-fetch using watch dir {} (configured path unavailable)", path);
                }
                return path;
            }
            lastIo = new IOException("目录不可访问: " + path);
        }
        String envKey = source.getEnvDirKey();
        throw new IllegalStateException("BOM 共享目录不可访问，已尝试: " + String.join(" → ", candidates)
                + (envKey == null || envKey.trim().isEmpty() ? "" : "；也可设置环境变量 " + envKey.trim())
                + (lastIo == null ? "" : "（" + lastIo.getMessage() + "）"));
    }

    static List<String> watchDirCandidates(PvaAutoFetchProperties.Source source) {
        List<String> candidates = new ArrayList<String>();
        String envKey = source == null ? null : source.getEnvDirKey();
        if (envKey != null && !envKey.trim().isEmpty()) {
            String fromEnv = System.getenv(envKey.trim());
            if (fromEnv != null && !fromEnv.trim().isEmpty()) {
                candidates.add(fromEnv.trim());
            }
        }
        if (source != null && source.getWatchDir() != null && !source.getWatchDir().trim().isEmpty()) {
            addCandidate(candidates, source.getWatchDir().trim());
        }
        if (!isWindows()) {
            addCandidate(candidates, LINUX_PMC_MOUNT);
        }
        return candidates;
    }

    private static void addCandidate(List<String> candidates, String path) {
        if (path == null || path.isEmpty()) {
            return;
        }
        for (String existing : candidates) {
            if (existing.equalsIgnoreCase(path)) {
                return;
            }
        }
        candidates.add(path);
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
    }

    static Path findLatestMatch(Path watchDir, String filePattern, List<String> excludeFilePatterns) throws IOException {
        if (!Files.isDirectory(watchDir)) {
            throw new IOException("目录不可访问: " + watchDir);
        }
        Pattern pattern = globToRegex(filePattern);
        List<Pattern> excludes = compileExcludePatterns(excludeFilePatterns);
        Path latest = null;
        FileTime latestTime = null;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(watchDir)) {
            for (Path entry : stream) {
                if (!Files.isRegularFile(entry)) {
                    continue;
                }
                String name = entry.getFileName().toString();
                if (!pattern.matcher(name).matches() || matchesAnyExclude(name, excludes)) {
                    continue;
                }
                FileTime modified = readModified(entry);
                if (latest == null || compareModified(modified, latestTime) > 0) {
                    latest = entry;
                    latestTime = modified;
                }
            }
        }
        if (latest == null) {
            throw new IOException("目录中未找到匹配文件: " + watchDir + " / " + filePattern
                    + (excludes.isEmpty() ? "" : "（已排除 DP 等文件）"));
        }
        return latest;
    }

    private static List<Pattern> compileExcludePatterns(List<String> excludeFilePatterns) {
        List<Pattern> excludes = new ArrayList<Pattern>();
        if (excludeFilePatterns == null) {
            return excludes;
        }
        for (String glob : excludeFilePatterns) {
            if (glob == null || glob.trim().isEmpty()) {
                continue;
            }
            excludes.add(globToRegex(glob.trim()));
        }
        return excludes;
    }

    private static boolean matchesAnyExclude(String fileName, List<Pattern> excludes) {
        for (Pattern exclude : excludes) {
            if (exclude.matcher(fileName).matches()) {
                return true;
            }
        }
        return false;
    }

    private static int compareModified(FileTime left, FileTime right) {
        if (left == null && right == null) {
            return 0;
        }
        if (left == null) {
            return -1;
        }
        if (right == null) {
            return 1;
        }
        return left.compareTo(right);
    }

    private static FileTime readModified(Path path) {
        try {
            return Files.getLastModifiedTime(path);
        } catch (IOException ex) {
            return null;
        }
    }

    static Pattern globToRegex(String glob) {
        String trimmed = glob == null ? "*" : glob.trim();
        StringBuilder regex = new StringBuilder("^");
        for (int i = 0; i < trimmed.length(); i++) {
            char ch = trimmed.charAt(i);
            if (ch == '*') {
                regex.append(".*");
            } else if (ch == '?') {
                regex.append('.');
            } else if ("\\.[]{}()+-^$|".indexOf(ch) >= 0) {
                regex.append('\\').append(ch);
            } else {
                regex.append(ch);
            }
        }
        regex.append('$');
        return Pattern.compile(regex.toString(), Pattern.CASE_INSENSITIVE);
    }

    private boolean isUnchanged(String sourceKey, Path file, FileTime modified) {
        Map<String, Object> lastSuccess = loadLastSuccess(sourceKey);
        if (lastSuccess == null || lastSuccess.isEmpty()) {
            return false;
        }
        String lastName = stringValue(lastSuccess.get("FileName"));
        Timestamp lastModified = (Timestamp) lastSuccess.get("FileModifiedAt");
        if (!file.getFileName().toString().equalsIgnoreCase(lastName)) {
            return false;
        }
        if (modified == null || lastModified == null) {
            return false;
        }
        return modified.toMillis() == lastModified.getTime();
    }

    private Map<String, Object> loadLastLog(String sourceKey) {
        ensureLogTable();
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT TOP 1 SourceKey, TriggerType, TriggerUser, FileName, Status, Message, InsertedRows, VersionNo, "
                        + "StartedAt, FinishedAt, ElapsedMs "
                        + "FROM dbo.PVA_AutoFetchLog WHERE SourceKey = ? ORDER BY Id DESC",
                sourceKey);
        return rows.isEmpty() ? new LinkedHashMap<String, Object>() : rows.get(0);
    }

    private Map<String, Object> loadLastSuccess(String sourceKey) {
        ensureLogTable();
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT TOP 1 FileName, FileModifiedAt FROM dbo.PVA_AutoFetchLog "
                        + "WHERE SourceKey = ? AND Status = N'SUCCESS' ORDER BY Id DESC",
                sourceKey);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private void writeLog(String sourceKey, String triggerType, String triggerUser, Path file, FileTime modified,
                          String status, String message, int insertedRows, String versionNo,
                          long startedMs, long finishedMs) {
        ensureLogTable();
        jdbcTemplate.update(
                "INSERT INTO dbo.PVA_AutoFetchLog "
                        + "(SourceKey, TriggerType, TriggerUser, FileName, FilePath, FileModifiedAt, Status, Message, "
                        + "InsertedRows, VersionNo, StartedAt, FinishedAt, ElapsedMs) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                sourceKey,
                triggerType,
                triggerUser,
                file.getFileName().toString(),
                file.toString(),
                modified == null ? null : Timestamp.from(modified.toInstant()),
                status,
                truncate(message, 2000),
                insertedRows,
                versionNo,
                Timestamp.from(Instant.ofEpochMilli(startedMs)),
                Timestamp.from(Instant.ofEpochMilli(finishedMs)),
                Math.max(0L, finishedMs - startedMs));
    }

    private static String truncate(String text, int max) {
        if (text == null) {
            return null;
        }
        return text.length() <= max ? text : text.substring(0, max);
    }

    private static String stringValue(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private void ensureLogTable() {
        jdbcTemplate.execute(
                "IF OBJECT_ID(N'dbo.PVA_AutoFetchLog', N'U') IS NULL "
                        + "CREATE TABLE dbo.PVA_AutoFetchLog ("
                        + "Id BIGINT IDENTITY(1,1) NOT NULL PRIMARY KEY, "
                        + "SourceKey NVARCHAR(64) NOT NULL, "
                        + "TriggerType NVARCHAR(20) NOT NULL, "
                        + "TriggerUser NVARCHAR(80) NULL, "
                        + "FileName NVARCHAR(260) NOT NULL, "
                        + "FilePath NVARCHAR(500) NULL, "
                        + "FileModifiedAt DATETIME NULL, "
                        + "Status NVARCHAR(20) NOT NULL, "
                        + "Message NVARCHAR(2000) NULL, "
                        + "InsertedRows INT NULL, "
                        + "VersionNo CHAR(6) NULL, "
                        + "StartedAt DATETIME NOT NULL, "
                        + "FinishedAt DATETIME NULL, "
                        + "ElapsedMs BIGINT NULL)");
        jdbcTemplate.execute(
                "IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_PVA_AutoFetchLog_SourceKey' "
                        + "AND object_id = OBJECT_ID(N'dbo.PVA_AutoFetchLog')) "
                        + "CREATE NONCLUSTERED INDEX IX_PVA_AutoFetchLog_SourceKey "
                        + "ON dbo.PVA_AutoFetchLog (SourceKey, Id DESC)");
    }
}
