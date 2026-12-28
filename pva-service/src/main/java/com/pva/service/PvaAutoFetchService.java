package com.pva.service;

import com.pva.config.PvaAutoFetchProperties;
import com.pva.dto.ImportResult;
import com.pva.excel.PvaExcelBytes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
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
            // 配了独立 cron 的源由 PvaAutoFetchScheduler 单独触发，不跟全局定时
            if (source.getCron() != null && !source.getCron().trim().isEmpty()) {
                continue;
            }
            results.add(runScheduledSource(key));
        }
        return results;
    }

    /** 按计划触发单个源（独立 cron 的源走这里）。 */
    public Map<String, Object> runScheduledSource(String key) {
        PvaAutoFetchProperties.Source source = properties.getSources().get(key);
        if (source == null || !source.isEnabled()) {
            Map<String, Object> skipped = new LinkedHashMap<String, Object>();
            skipped.put("sourceKey", key);
            skipped.put("status", "SKIPPED");
            skipped.put("message", "源未启用");
            return skipped;
        }
        try {
            return runOne(key, "scheduled", resolveTriggerUser(null, true));
        } catch (Exception ex) {
            log.warn("auto-fetch scheduled failed source={}: {}", key, ex.getMessage());
            Map<String, Object> failed = new LinkedHashMap<String, Object>();
            failed.put("sourceKey", key);
            failed.put("status", "FAILED");
            failed.put("message", ex.getMessage());
            return failed;
        }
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
            try {
                picked = pickImportFile(source);
            } catch (IOException ex) {
                if (skipWhenSourceUnavailable(sourceKey)) {
                    return skipUnavailable(sourceKey, triggerType, triggerUser, started, ex.getMessage());
                }
                throw ex;
            }
            Path watchDir = picked.getParent() == null ? picked : picked.getParent();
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
            if (isUnchanged(sourceKey, picked, modified)
                    && (PvaExcelBytes.hasZipMagicOnDisk(picked) || source.isPlainText())) {
                result.put("status", "SKIPPED");
                result.put("message", "文件未变化，跳过导入");
                writeLog(sourceKey, triggerType, triggerUser, picked, modified, "SKIPPED",
                        result.get("message").toString(), 0, null, started, System.currentTimeMillis());
                return result;
            }
            Path importPath = picked;
            Path downloaded = null;
            // Linux 挂载常为 DLP 密文：找 Windows 解密助手拿明文。
            // Windows 本机 Java 读不了密文，但不配解密 URL 时直接交给导入（loadExcelBytes 会走 python 解密）。
            // plainText 源（如 SAP 导出的 GBK TSV）不加密，任何 OS 都直接读。
            if (!PvaExcelBytes.hasZipMagicOnDisk(picked) && !source.isPlainText()
                    && (!isWindows() || !decryptUrl().isEmpty())) {
                String originalName = picked.getFileName().toString();
                downloaded = downloadDecryptedBom(originalName, source.getDecryptKind());
                importPath = downloaded;
                fileName = originalName;
                result.put("fileName", fileName);
                result.put("filePath", "windows-decrypt:" + decryptUrl());
                result.put("watchDir", "Windows解密机");
            }
            ImportResult imported;
            try {
                imported = importService.importExcelFromPath(source.getTableKey(), importPath);
            } finally {
                if (downloaded != null) {
                    Files.deleteIfExists(downloaded);
                }
            }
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

    /** 主数据/库存：目录或文件暂时没有时跳过，保留上次全表，避免定时任务报错。 */
    private static boolean skipWhenSourceUnavailable(String sourceKey) {
        return "sap-inventory".equals(sourceKey) || "material-master".equals(sourceKey);
    }

    private Map<String, Object> skipUnavailable(String sourceKey, String triggerType, String triggerUser,
                                                long started, String message) {
        Map<String, Object> result = new LinkedHashMap<String, Object>();
        result.put("sourceKey", sourceKey);
        result.put("triggerType", triggerType);
        result.put("triggerUser", triggerUser);
        result.put("status", "SKIPPED");
        result.put("message", "本次未取到文件，保留上次数据：" + message);
        writeLog(sourceKey, triggerType, triggerUser, null, null, "SKIPPED",
                result.get("message").toString(), 0, null, started, System.currentTimeMillis());
        log.warn("auto-fetch skip source={}: {}", sourceKey, message);
        return result;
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
        item.put("filePattern", source.getFilePattern());
        item.put("excludeFilePatterns", source.getExcludeFilePatterns());
        item.put("cron", source.getCron() == null || source.getCron().trim().isEmpty()
                ? properties.getCron() : source.getCron());
        item.put("envDirKey", source.getEnvDirKey());
        item.put("watchDirCandidates", watchDirCandidates(source));
        Map<String, Object> last = loadLastLog(sourceKey);
        item.put("lastRun", last);
        try {
            // 与 run 一致：按候选目录顺序找最新匹配（inbox 空则继续 /mnt/pmc_rd 等）
            Path picked = pickImportFile(source);
            Path parent = picked.getParent();
            item.put("resolvedWatchDir", parent == null ? null : parent.toString());
            item.put("latestFile", picked.getFileName().toString());
            FileTime modified = readModified(picked);
            item.put("latestModifiedAt", modified == null ? null : modified.toInstant().toString());
            if (!PvaExcelBytes.hasZipMagicOnDisk(picked)) {
                item.put("dirWarning",
                        "当前选中文件在服务器上可能为 DLP 密文；抓取时将走解密机或 read_binary（与立即抓取相同）");
            }
        } catch (Exception ex) {
            item.put("resolvedWatchDir", resolveWatchDirSafe(source));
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

    private String decryptUrl() {
        String env = System.getenv("PVA_BOM_DECRYPT_URL");
        if (env != null && !env.trim().isEmpty()) {
            return env.trim();
        }
        String configured = properties.getWindowsDecryptUrl();
        return configured == null ? "" : configured.trim();
    }

    /** 挂载上是密文时，向唯一一台 Windows 解密机要明文。所有用户的点击都走这里。 */
    private Path downloadDecryptedBom(String cacheFileName, String decryptKind) throws IOException {
        String url = decryptUrl();
        if (url.isEmpty()) {
            throw new IOException("共享目录在服务器上是加密文件，Linux 不能解密。"
                    + "请在一台常开、且能打开 \\\\sznas01\\...\\PMC（物控组&RD物料组) 的 Windows 上运行"
                    + " start-bom-decrypt-helper.ps1 -Lan，并把环境变量 PVA_BOM_DECRYPT_URL 设为 http://该机IP:18765/latest 。"
                    + "设置之后，任何同事在网页上点抓取，都由服务器去问这台机器，不用每人安装。");
        }
        String kind = decryptKind == null ? "" : decryptKind.trim();
        if (!kind.isEmpty()) {
            url = url + (url.contains("?") ? "&" : "?") + "kind=" + kind;
        }
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(8000);
        conn.setReadTimeout(180000);
        String token = System.getenv("PVA_BOM_HELPER_TOKEN");
        if (token != null && !token.trim().isEmpty()) {
            conn.setRequestProperty("X-Bom-Token", token.trim());
        }
        int code = conn.getResponseCode();
        if (code != 200) {
            throw new IOException("Windows 解密机返回 HTTP " + code + " " + readLimited(conn.getErrorStream()));
        }
        Path tmp = Files.createTempFile("bom-plain-", ".xlsx");
        try (InputStream in = conn.getInputStream()) {
            Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
        }
        if (!PvaExcelBytes.hasZipMagicOnDisk(tmp)) {
            Files.deleteIfExists(tmp);
            throw new IOException("解密机返回的内容不是 xlsx");
        }
        cachePlainBom(tmp, cacheFileName);
        log.info("BOM auto-fetch decrypted via {}", url);
        return tmp;
    }

    /** 解密成功后写入 autofetch-inbox，下次 cron/抓取可直接用明文。 */
    private void cachePlainBom(Path plainTmp, String fileName) {
        try {
            Path inbox = resolvePlainInboxDir();
            if (inbox == null) {
                return;
            }
            Files.createDirectories(inbox);
            String safe = fileName == null || fileName.trim().isEmpty()
                    ? "RD需求汇总-plain.xlsx"
                    : fileName.trim();
            Path dest = inbox.resolve(safe);
            Files.copy(plainTmp, dest, StandardCopyOption.REPLACE_EXISTING);
            log.info("cached decrypted BOM -> {}", dest);
        } catch (Exception ex) {
            log.warn("cache plain BOM skipped: {}", ex.getMessage());
        }
    }

    private Path resolvePlainInboxDir() {
        String plain = System.getenv("PVA_AUTO_FETCH_BOM_PLAIN_DIR");
        if (plain != null && !plain.trim().isEmpty()) {
            return Paths.get(plain.trim());
        }
        Path dataInbox = Paths.get(System.getProperty("user.dir", ".")).resolve("data")
                .resolve("autofetch-inbox");
        Path cwdInbox = Paths.get(System.getProperty("user.dir", ".")).resolve("autofetch-inbox");
        if (Files.isDirectory(dataInbox)) {
            return dataInbox;
        }
        return cwdInbox;
    }

    private static String readLimited(InputStream in) {
        if (in == null) {
            return "";
        }
        try (InputStream stream = in) {
            byte[] buf = stream.readNBytes(300);
            return new String(buf, java.nio.charset.StandardCharsets.UTF_8).trim();
        } catch (IOException ex) {
            return "";
        }
    }

    /**
     * 多个目录里选「能当 xlsx 打开」的最新文件。
     * Linux 上 /mnt/pmc_rd 常是 DLP 密文（无 PK 头）；若 autofetch-inbox 里有 Windows 解密后的同名文件，用那一份。
     * Windows 上密文仍可选，交给 read_binary（本机 DLP 会透明解密）。
     */
    private Path pickImportFile(PvaAutoFetchProperties.Source source) throws IOException {
        IOException last = null;
        Path encrypted = null;
        for (String raw : watchDirCandidates(source)) {
            Path dir = Paths.get(raw);
            if (!Files.isDirectory(dir)) {
                continue;
            }
            for (Path searchDir : searchDirs(dir, source.isLatestSubdir())) {
                Path match;
                try {
                    match = findLatestMatch(searchDir, source.getFilePattern(), source.getExcludeFilePatterns());
                } catch (IOException ex) {
                    last = ex;
                    continue;
                }
                if (PvaExcelBytes.hasZipMagicOnDisk(match) || source.isPlainText()) {
                    if (encrypted != null) {
                        log.info("BOM auto-fetch skip encrypted {}, use plaintext {}", encrypted, match);
                    }
                    return match;
                }
                log.warn("BOM auto-fetch file is not xlsx zip (DLP ciphertext on this OS?): {}", match);
                if (encrypted == null) {
                    encrypted = match;
                }
                break;
            }
        }
        // Linux 上挂载常为密文：仍返回路径，由 runOne → downloadDecryptedBom（PVA_BOM_DECRYPT_URL）取明文。
        // 旧逻辑在此直接抛错，导致解密助手永远走不到。
        if (encrypted != null) {
            return encrypted;
        }
        if (last != null) {
            throw last;
        }
        throw new IOException("没有可访问的 BOM 目录");
    }

    /** latestSubdir 源：目录本身 + 子目录按修改时间倒序（日期目录名并列时按名字倒序）。 */
    private static List<Path> searchDirs(Path dir, boolean latestSubdir) throws IOException {
        if (!latestSubdir) {
            return java.util.Collections.singletonList(dir);
        }
        List<Path> subdirs = new ArrayList<Path>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path entry : stream) {
                if (Files.isDirectory(entry)) {
                    subdirs.add(entry);
                }
            }
        }
        subdirs.sort((a, b) -> {
            // 日期目录名（如 20261228）从新到旧；非日期名目录排最后
            int byName = sortKey(b).compareTo(sortKey(a));
            if (byName != 0) {
                return byName;
            }
            return readModifiedSafe(b).compareTo(readModifiedSafe(a));
        });
        List<Path> out = new ArrayList<Path>();
        out.add(dir);
        out.addAll(subdirs);
        return out;
    }

    /** 8 位日期目录名参与「最新日期优先」排序，其它目录名排最后。 */
    private static String sortKey(Path path) {
        String name = path.getFileName() == null ? "" : path.getFileName().toString();
        return name.matches("\\d{8}") ? name : "";
    }

    private static FileTime readModifiedSafe(Path path) {
        FileTime modified = readModified(path);
        return modified == null ? FileTime.fromMillis(0L) : modified;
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
        // Linux：优先 Windows publish 写入的明文 inbox，再试 NAS 挂载（常为 DLP 加密包）
        if (!isWindows()) {
            String plain = System.getenv("PVA_AUTO_FETCH_BOM_PLAIN_DIR");
            if (plain != null && !plain.trim().isEmpty()) {
                addCandidate(candidates, plain.trim());
            }
            String scriptsDir = System.getenv("PVA_SCRIPTS_DIR");
            if (scriptsDir != null && !scriptsDir.trim().isEmpty()) {
                addCandidate(candidates, Paths.get(scriptsDir.trim()).resolve("..")
                        .resolve("autofetch-inbox").normalize().toString());
            }
            Path cwdInbox = Paths.get(System.getProperty("user.dir", ".")).resolve("autofetch-inbox");
            addCandidate(candidates, cwdInbox.toString());
            addCandidate(candidates, Paths.get(System.getProperty("user.dir", ".")).resolve("data")
                    .resolve("autofetch-inbox").toString());
        }
        String envKey = source == null ? null : source.getEnvDirKey();
        if (envKey != null && !envKey.trim().isEmpty()) {
            String fromEnv = System.getenv(envKey.trim());
            if (fromEnv != null && !fromEnv.trim().isEmpty()) {
                addCandidate(candidates, fromEnv.trim());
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
                file == null ? null : file.getFileName().toString(),
                file == null ? null : file.toString(),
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
