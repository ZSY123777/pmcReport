package com.pva.dataclean;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 数据清洗存档库：每次上传 → 清洗 → 落盘，保留 {@code pva.data-clean.retention-days} 天
 * （默认 30 天），过期文件由 {@link DataCleanRetentionScheduler} 每天扫一次删掉。
 *
 * <p>为什么不设份数上限只设期限：用户可能一天反复传十几次，按份数限制会误删刚传的；
 * 按「上传日期」判断更符合业务直觉（一个月前的文件没人再看）。</p>
 */
@Service
public class DataCleanArchiveStore {

    private static final Logger log = LoggerFactory.getLogger(DataCleanArchiveStore.class);

    private static final String INDEX_NAME = "index.json";
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Value("${pva.data-clean.directory:./data/data-clean}")
    private String directory;

    @Value("${pva.data-clean.max-size-mb:1024}")
    private int maxSizeMb;

    /** 保留天数（含当天）：超过这个天数的存档在每日清理时删除。 */
    @Value("${pva.data-clean.retention-days:30}")
    private int retentionDays;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private Path baseDir() {
        return Paths.get(directory).toAbsolutePath().normalize();
    }

    private Path indexFile() {
        return baseDir().resolve(INDEX_NAME);
    }

    public int retentionDays() {
        return retentionDays <= 0 ? 30 : retentionDays;
    }

    // ============================================================ 读写

    /** 列表：新的在前。 */
    public synchronized List<Map<String, Object>> list() {
        List<Map<String, Object>> result = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> entry : readIndex()) {
            if (entry == null || !isSafeId(str(entry.get("id")))) {
                continue;
            }
            result.add(toItem(entry));
        }
        return result;
    }

    /**
     * 保存一份清洗结果（从已清洗好的临时文件移动，不整读进内存）。
     *
     * @param originalName 原始文件名（展示用，会加「-yyyyMMdd（已清洗）」后缀）
     * @param cleanedFile  清洗产物（本方法会把它移走；调用方不必再删）
     */
    public synchronized Map<String, Object> saveFromFile(String originalName, Path cleanedFile,
                                                         Map<String, Object> stats, String uploader)
            throws IOException {
        if (cleanedFile == null || !Files.isRegularFile(cleanedFile)) {
            throw new IllegalArgumentException("清洗结果为空，未保存");
        }
        long size = Files.size(cleanedFile);
        if (size <= 0) {
            throw new IllegalArgumentException("清洗结果为空，未保存");
        }
        Files.createDirectories(baseDir());
        String id = UUID.randomUUID().toString().replace("-", "");
        Path target = baseDir().resolve(id + ".xlsx");
        try {
            Files.move(cleanedFile, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            // 跨卷 move 会抛错：退化成拷贝
            Files.copy(cleanedFile, target, StandardCopyOption.REPLACE_EXISTING);
            Files.deleteIfExists(cleanedFile);
        }

        String fileName = sanitizeFileName(originalName);
        Map<String, Object> entry = new LinkedHashMap<String, Object>();
        entry.put("id", id);
        entry.put("fileName", withCleanSuffix(fileName));
        entry.put("sourceName", fileName);
        entry.put("size", Long.valueOf(size));
        entry.put("uploadedAt", LocalDateTime.now().format(TS));
        entry.put("uploadDate", LocalDate.now().toString());
        entry.put("uploadedBy", StringUtils.hasText(uploader) ? uploader.trim() : "");
        entry.put("expireDate", LocalDate.now().plusDays(retentionDays()).toString());
        if (stats != null && !stats.isEmpty()) {
            entry.put("stats", stats);
        }

        List<Map<String, Object>> index = readIndex();
        index.add(0, entry);
        writeIndex(index);
        log.info("数据清洗存档已保存 id={} name={} size={} by={} 保留{}天",
                id, entry.get("fileName"), humanSize(size), uploader, retentionDays());
        return toItem(entry);
    }

    /** 读取字节（小文件下载用）。 */
    public synchronized byte[] read(String id) throws IOException {
        return Files.readAllBytes(filePath(id));
    }

    /** 文件路径（大文件下载走流式，避免整读进内存）。 */
    public synchronized Path filePath(String id) throws IOException {
        Map<String, Object> entry = find(id);
        if (entry == null) {
            throw new FileNotFoundException("存档不存在或已过期被清理");
        }
        Path path = baseDir().resolve(id + ".xlsx");
        if (!Files.isRegularFile(path)) {
            throw new FileNotFoundException("文件已丢失，请重新上传");
        }
        return path;
    }

    public synchronized Map<String, Object> findItem(String id) {
        Map<String, Object> entry = find(id);
        return entry == null ? null : toItem(entry);
    }

    public synchronized String delete(String id) throws IOException {
        if (!isSafeId(id)) {
            throw new IllegalArgumentException("存档 id 不合法");
        }
        List<Map<String, Object>> index = readIndex();
        String removed = "";
        boolean found = false;
        for (int i = 0; i < index.size(); i++) {
            Map<String, Object> entry = index.get(i);
            if (entry != null && id.equals(str(entry.get("id")))) {
                removed = str(entry.get("fileName"));
                index.remove(i);
                found = true;
                break;
            }
        }
        if (!found) {
            throw new FileNotFoundException("存档不存在或已被删除");
        }
        writeIndex(index);
        Files.deleteIfExists(baseDir().resolve(id + ".xlsx"));
        log.info("数据清洗存档已删除 id={} name={}", id, removed);
        return removed;
    }

    /** 建临时文件（上传落盘 → 流式清洗 → 存档的中间态）。 */
    public Path newTempFile(String prefix, String suffix) throws IOException {
        Path dir = baseDir().resolve("tmp");
        Files.createDirectories(dir);
        return Files.createTempFile(dir, prefix, suffix);
    }

    /**
     * 同用户上一份 RD 物料总需求清洗结果（列表按新→旧，跳过与 {@code currentSourceName} 同名的最新一条）。
     */
    public synchronized Path findPreviousRdDemand(String uploader, String currentSourceName) throws IOException {
        String me = uploader == null ? "" : uploader.trim();
        for (Map<String, Object> item : list()) {
            if (item == null) {
                continue;
            }
            String by = str(item.get("uploadedBy"));
            if (!me.isEmpty() && !by.equalsIgnoreCase(me)) {
                continue;
            }
            String src = str(item.get("sourceName"));
            if (src.isEmpty()) {
                src = str(item.get("fileName"));
            }
            if (!looksLikeRdDemandWorkbook(src)) {
                continue;
            }
            String id = str(item.get("id"));
            if (isSafeId(id)) {
                Path path = baseDir().resolve(id + ".xlsx");
                if (Files.isRegularFile(path)) {
                    return path;
                }
            }
        }
        return null;
    }

    private static boolean looksLikeRdDemandWorkbook(String name) {
        if (!StringUtils.hasText(name)) {
            return false;
        }
        String n = name.toLowerCase(Locale.ROOT);
        return n.contains("rd") && (n.contains("物料") || n.contains("需求") || n.contains("总需求"));
    }

    // ============================================================ 过期清理

    /**
     * 删掉超过保留期的存档，返回删除条数。
     *
     * <p>判据是 {@code uploadDate}（上传那天），不是文件 mtime ——
     * 拷贝/备份工具会改 mtime，靠它判断会误删刚上传的文件。</p>
     */
    public synchronized int purgeExpired() {
        int days = retentionDays();
        List<Map<String, Object>> index = readIndex();
        List<Map<String, Object>> keep = new ArrayList<Map<String, Object>>();
        List<String> removedIds = new ArrayList<String>();
        List<String> removedNames = new ArrayList<String>();
        for (Map<String, Object> entry : index) {
            if (entry == null) {
                continue;
            }
            LocalDate uploaded = parseDate(str(entry.get("uploadDate")));
            if (uploaded == null) {
                uploaded = parseDateTime(str(entry.get("uploadedAt")));
            }
            if (uploaded == null) {
                // 日期解析不出来：宁可不删，记一条告警等人工确认
                log.warn("数据清洗存档上传日期无法解析，暂不清理 id={} at={}",
                        entry.get("id"), entry.get("uploadedAt"));
                keep.add(entry);
                continue;
            }
            if (ChronoUnit.DAYS.between(uploaded, LocalDate.now()) >= days) {
                removedIds.add(str(entry.get("id")));
                removedNames.add(str(entry.get("fileName")));
            } else {
                keep.add(entry);
            }
        }
        if (removedIds.isEmpty()) {
            log.info("数据清洗过期清理：无需删除（保留 {} 天，现有 {} 份）", days, index.size());
            return 0;
        }
        try {
            writeIndex(keep);
        } catch (IOException e) {
            // 索引写不进去就绝不删文件：否则会出现「索引还在、磁盘没了」的半截状态
            log.warn("数据清洗过期清理中断（索引写入失败，未删除任何文件）: {}", e.getMessage());
            return 0;
        }
        for (String id : removedIds) {
            if (!isSafeId(id)) {
                continue;
            }
            try {
                Files.deleteIfExists(baseDir().resolve(id + ".xlsx"));
            } catch (IOException e) {
                log.warn("删除过期清洗文件失败 id={}: {}", id, e.getMessage());
            }
        }
        deleteOrphans(keep);
        log.info("数据清洗过期清理：删除 {} 份（保留 {} 天）{}", removedIds.size(), days, removedNames);
        return removedIds.size();
    }

    /**
     * 清理孤儿文件 + 残留临时文件。
     *
     * <p>临时文件（{@code tmp/raw-*}、{@code tmp/clean-*}）如果有 1 天没动过，
     * 说明是中断的上传留下的，直接删 —— 一次 587MB 的失败上传能占掉半个 GB。</p>
     */
    private void deleteOrphans(List<Map<String, Object>> index) {
        Path dir = baseDir();
        if (!Files.isDirectory(dir)) {
            return;
        }
        java.util.Set<String> known = new java.util.HashSet<String>();
        for (Map<String, Object> e : index) {
            if (e != null) {
                known.add(str(e.get("id")) + ".xlsx");
            }
        }
        try (java.util.stream.Stream<Path> stream = Files.list(dir)) {
            stream.forEach(p -> {
                String name = p.getFileName().toString();
                if (name.equals(INDEX_NAME) || name.equals(INDEX_NAME + ".tmp")) {
                    return;
                }
                if (known.contains(name) || !name.endsWith(".xlsx")) {
                    return;
                }
                try {
                    Files.deleteIfExists(p);
                    log.info("清理孤儿清洗文件 {}", name);
                } catch (IOException e) {
                    log.warn("清理孤儿文件失败 {}: {}", name, e.getMessage());
                }
            });
        } catch (IOException e) {
            log.warn("列出清洗目录失败: {}", e.getMessage());
        }
        purgeStaleTemp(dir.resolve("tmp"));
    }

    /** 清掉 1 天没动过的临时文件（中断的上传/清洗留下的）。 */
    private void purgeStaleTemp(Path tmpDir) {
        if (!Files.isDirectory(tmpDir)) {
            return;
        }
        long deadline = System.currentTimeMillis() - 24L * 3600 * 1000;
        try (java.util.stream.Stream<Path> stream = Files.list(tmpDir)) {
            stream.forEach(p -> {
                try {
                    if (Files.isRegularFile(p) && Files.getLastModifiedTime(p).toMillis() < deadline) {
                        Files.deleteIfExists(p);
                        log.info("清理残留临时文件 {}", p.getFileName());
                    }
                } catch (IOException ignore) {
                    // 单个文件失败不影响其它
                }
            });
        } catch (IOException e) {
            log.warn("列出临时目录失败: {}", e.getMessage());
        }
    }

    /** 当前磁盘占用量（字节），给页面显示「已用多少」。 */
    public long usedBytes() {
        Path dir = baseDir();
        if (!Files.isDirectory(dir)) {
            return 0L;
        }
        final long[] total = new long[]{0L};
        try (java.util.stream.Stream<Path> stream = Files.list(dir)) {
            stream.forEach(p -> {
                try {
                    if (Files.isRegularFile(p)) {
                        total[0] += Files.size(p);
                    }
                } catch (IOException ignore) {
                    // 忽略单个文件
                }
            });
        } catch (IOException e) {
            return 0L;
        }
        return total[0];
    }

    // ============================================================ 内部工具

    private Map<String, Object> find(String id) {
        if (!isSafeId(id)) {
            return null;
        }
        for (Map<String, Object> entry : readIndex()) {
            if (entry != null && id.equals(str(entry.get("id")))) {
                return entry;
            }
        }
        return null;
    }

    private Map<String, Object> toItem(Map<String, Object> entry) {
        Map<String, Object> item = new LinkedHashMap<String, Object>(entry);
        Object size = entry.get("size");
        long bytes = size instanceof Number ? ((Number) size).longValue() : 0L;
        item.put("sizeText", humanSize(bytes));
        LocalDate up = parseDate(str(entry.get("uploadDate")));
        if (up == null) {
            up = parseDateTime(str(entry.get("uploadedAt")));
        }
        if (up != null) {
            long age = ChronoUnit.DAYS.between(up, LocalDate.now());
            item.put("ageDays", Long.valueOf(age));
            item.put("daysLeft", Long.valueOf(Math.max(0L, retentionDays() - age)));
        }
        return item;
    }

    /** 只接受 32 位十六进制 id，挡住 ../ 之类的路径穿越。 */
    private static boolean isSafeId(String id) {
        return id != null && id.matches("[0-9a-fA-F]{32}");
    }

    private List<Map<String, Object>> readIndex() {
        Path f = indexFile();
        if (!Files.isRegularFile(f)) {
            return new ArrayList<Map<String, Object>>();
        }
        try {
            JavaType type = objectMapper.getTypeFactory()
                    .constructCollectionType(List.class, Map.class);
            List<Map<String, Object>> list = objectMapper.readValue(f.toFile(), type);
            return list == null ? new ArrayList<Map<String, Object>>() : list;
        } catch (Exception e) {
            log.warn("数据清洗索引解析失败，按空索引处理: {}", e.getMessage());
            return new ArrayList<Map<String, Object>>();
        }
    }

    private void writeIndex(List<Map<String, Object>> index) throws IOException {
        Files.createDirectories(baseDir());
        Path tmp = baseDir().resolve(INDEX_NAME + ".tmp");
        objectMapper.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), index);
        Files.move(tmp, indexFile(), StandardCopyOption.REPLACE_EXISTING);
    }

    private static LocalDate parseDate(String s) {
        if (!StringUtils.hasText(s)) {
            return null;
        }
        try {
            return LocalDate.parse(s.trim());
        } catch (Exception e) {
            return null;
        }
    }

    private static LocalDate parseDateTime(String s) {
        if (!StringUtils.hasText(s)) {
            return null;
        }
        try {
            return LocalDateTime.parse(s.trim(), TS).toLocalDate();
        } catch (Exception e) {
            return null;
        }
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    public static String humanSize(long bytes) {
        if (bytes >= 1024L * 1024L * 1024L) {
            return String.format(Locale.ROOT, "%.2f GB", bytes / 1024.0 / 1024.0 / 1024.0);
        }
        if (bytes >= 1024L * 1024L) {
            return String.format(Locale.ROOT, "%.1f MB", bytes / 1024.0 / 1024.0);
        }
        return String.format(Locale.ROOT, "%.0f KB", bytes / 1024.0);
    }

    private static String sanitizeFileName(String name) {
        String n = StringUtils.hasText(name) ? name.trim() : "数据清洗.xlsx";
        n = n.replaceAll("[\\\\/:*?\"<>|]", "_");
        if (n.length() > 120) {
            int dot = n.lastIndexOf('.');
            String ext = dot > 0 ? n.substring(dot) : "";
            n = n.substring(0, Math.min(120 - ext.length(), n.length())) + ext;
        }
        return n;
    }

    private static final ZoneId CLEAN_NAME_ZONE = ZoneId.of("Asia/Shanghai");

    /** 例：{@code RD物料总需求--2026.xlsx} → {@code RD物料总需求--2026-20261221（已清洗）.xlsx} */
    private static String withCleanSuffix(String name) {
        String stamp = LocalDate.now(CLEAN_NAME_ZONE).format(DateTimeFormatter.BASIC_ISO_DATE);
        int dot = name.lastIndexOf('.');
        String base = dot > 0 ? name.substring(0, dot) : name;
        String ext = dot > 0 ? name.substring(dot) : ".xlsx";
        base = base.replaceAll("-\\d{8}（已清洗）$", "").replaceAll("-已清洗$", "");
        return base + "-" + stamp + "（已清洗）" + ext;
    }

    /** 上传前粗校验（后缀 / 大小）。 */
    public void validateUpload(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请选择要清洗的 Excel 文件");
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        String lower = name.toLowerCase(Locale.ROOT);
        if (!lower.endsWith(".xlsx") && !lower.endsWith(".xlsm")) {
            throw new IllegalArgumentException("只支持 .xlsx / .xlsm（.xls 老格式请先在 Excel 里另存为 xlsx）");
        }
        long maxBytes = Math.max(1, maxSizeMb) * 1024L * 1024L;
        if (file.getSize() > maxBytes) {
            throw new IllegalArgumentException("文件不能超过 " + maxSizeMb + "MB，当前 "
                    + humanSize(file.getSize()));
        }
    }
}
