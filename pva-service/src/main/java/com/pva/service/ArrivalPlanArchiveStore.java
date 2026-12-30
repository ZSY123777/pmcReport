package com.pva.service;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 到料计划存档库：每次上传的 xlsx 原样落盘（样式、公式、合并、行列折叠状态全部保留），
 * 不再新建飞书表格，因此**链接/表 ID 永远不变**，也不需要重新给应用授权。
 *
 * <p>索引写 {@code index.json}：id / 原名 / 大小 / 上传人 / 时间 / 内含采购名单。
 * 采购名单在上传时用 {@link ArrivalPlanArchiveFilter#scan(byte[])} 解析出来，
 * 供前端展示「本文件可释放给谁」，也用于判断某人能否看这份存档。</p>
 */
@Slf4j
@Service
public class ArrivalPlanArchiveStore {

    private static final String INDEX_NAME = "index.json";
    private static final int MAX_KEEP = 60;
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 存放目录 */
    @Value("${pva.arrival-plan-archive.directory:./data/arrival-plan-archive}")
    private String directory;

    /** 单个文件上限（MB） */
    @Value("${pva.arrival-plan-archive.max-size-mb:120}")
    private int maxSizeMb;

    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 同一份存档的保存队列。公平锁：先提交的人先把本人行写进总表并生成新视图，
     * 后提交的人等这步做完，再基于那份新总表合并自己的行。
     */
    private final ConcurrentHashMap<String, ReentrantLock> writeLocks =
            new ConcurrentHashMap<String, ReentrantLock>();

    public ReentrantLock writeLock(String id) {
        return writeLocks.computeIfAbsent(id, k -> new ReentrantLock(true));
    }

    private Path baseDir() {
        return Paths.get(directory).toAbsolutePath().normalize();
    }

    private Path indexFile() {
        return baseDir().resolve(INDEX_NAME);
    }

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

    /** 上传一份 xlsx，返回新条目元信息（含解析出的采购名单）。 */
    public synchronized Map<String, Object> save(MultipartFile file, String uploader) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("文件不能为空");
        }
        String original = file.getOriginalFilename();
        ArrivalPlanArchiveFilter.requireExcelName(original);
        long maxBytes = Math.max(1, maxSizeMb) * 1024L * 1024L;
        if (file.getSize() > maxBytes) {
            throw new IllegalArgumentException("文件大小不能超过 " + maxSizeMb + "MB");
        }
        Files.createDirectories(baseDir());
        String id = UUID.randomUUID().toString().replace("-", "");
        Path tmp = baseDir().resolve(id + ".xlsx.tmp");
        byte[] data;
        try (InputStream in = file.getInputStream()) {
            Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
        }
        try {
            data = Files.readAllBytes(tmp);
            ArrivalPlanArchiveFilter.requireZip(data);
            // 本簿公式保留；链接本地/其它工作簿的公式改成缓存值后再落盘
            data = ArrivalPlanUploadFormulaNormalizer.normalize(data);
            // 行/列的隐藏、折叠状态原样保留，本地和在线按同一套实际列位置粘贴。
            Files.write(baseDir().resolve(id + ".xlsx"), data);
            Files.deleteIfExists(tmp);
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(tmp);
            throw e;
        }

        List<String> owners = new ArrayList<String>();
        List<String> sheetNames = new ArrayList<String>();
        List<String> summaryOwners = new ArrayList<String>();
        String parseWarn = "";
        try {
            ArrivalPlanArchiveFilter.Scan scan = ArrivalPlanArchiveFilter.scan(data);
            owners.addAll(scan.owners);
            sheetNames.addAll(scan.rowCountBySheet.keySet());
            // 分发热名单只取「RD瓶颈（汇总)」采购列，避免其它 Sheet 的说明文字
            // 被当成采购，生成几十份无用视图、拖慢上传。
            String summary = ArrivalPlanArchiveFilter.pickSummarySheet(sheetNames);
            Integer ownerCol = summary == null ? null : scan.ownerColBySheet.get(summary);
            List<String> colVals = summary == null ? null : scan.cellsBySheet.get(summary);
            if (ownerCol != null && ownerCol >= 0 && colVals != null) {
                java.util.Set<String> seen = new java.util.LinkedHashSet<String>();
                for (String o : colVals) {
                    if (ArrivalPlanArchiveFilter.isLikelyPersonName(o)) {
                        seen.add(ArrivalPlanArchiveFilter.plainName(o));
                    }
                }
                summaryOwners.addAll(seen);
            } else {
                summaryOwners.addAll(owners);
            }
        } catch (Exception e) {
            // 解析失败也要落盘：至少能原样下载，只是无法按采购分发
            parseWarn = e.getMessage();
            log.warn("到料计划存档解析采购列失败（文件已保存）id={}: {}", id, e.getMessage());
        }

        Map<String, Object> entry = new LinkedHashMap<String, Object>();
        entry.put("id", id);
        entry.put("fileName", sanitizeFileName(original));
        entry.put("size", data.length);
        entry.put("uploadedAt", LocalDateTime.now().format(TS));
        entry.put("uploadedBy", StringUtils.hasText(uploader) ? uploader.trim() : "");
        entry.put("owners", owners);
        entry.put("summaryOwners", summaryOwners);
        entry.put("sheetNames", sheetNames);

        List<Map<String, Object>> index = readIndex();
        index.add(0, entry);
        trim(index);
        writeIndex(index);

        log.info("到料计划存档已保存 id={} name={} size={} owners={} by={}",
                id, entry.get("fileName"), file.getSize(), owners.size(), uploader);
        Map<String, Object> item = toItem(entry);
        if (StringUtils.hasText(parseWarn)) {
            item.put("parseWarn", parseWarn);
        }
        return item;
    }

    /** 读取原始字节。 */
    public synchronized ArchiveFile read(String id) throws IOException {
        return readInternal(id, true);
    }

    /**
     * 按登录人裁剪后的字节：管理员/上传人拿原文件，其它人只保留本人采购行。
     *
     * @param seeAll 是否可看整表
     */
    public synchronized ArchiveFile readForViewer(String id, String viewer, boolean seeAll)
            throws IOException {
        ArchiveFile raw = readInternal(id, false);
        if (seeAll) {
            return raw;
        }
        byte[] filtered = ArrivalPlanArchiveFilter.filterForViewer(raw.getData(), viewer, false, null);
        ArchiveFile out = new ArchiveFile();
        out.setData(filtered);
        out.setFileName(raw.getFileName());
        out.setEntry(raw.getEntry());
        return out;
    }

    /** 原始文件磁盘路径（不存在返回 null）。 */
    public Path filePath(String id) {
        if (!isSafeId(id)) {
            return null;
        }
        if (find(id) == null) {
            return null;
        }
        Path path = baseDir().resolve(id + ".xlsx");
        return Files.isRegularFile(path) ? path : null;
    }

    /** 删除一份存档，返回被删的原文件名。 */
    public synchronized String delete(String id) throws IOException {
        if (!isSafeId(id)) {
            throw new IllegalArgumentException("存档 id 不合法");
        }
        List<Map<String, Object>> index = readIndex();
        String removedName = "";
        boolean found = false;
        for (int i = 0; i < index.size(); i++) {
            Map<String, Object> entry = index.get(i);
            if (entry != null && id.equals(str(entry.get("id")))) {
                removedName = str(entry.get("fileName"));
                index.remove(i);
                found = true;
                break;
            }
        }
        if (!found) {
            throw new FileNotFoundException("存档不存在或已被删除");
        }
        writeIndex(index);
        try {
            Files.deleteIfExists(baseDir().resolve(id + ".xlsx"));
        } catch (IOException e) {
            log.warn("删除到料计划存档文件失败 id={}: {}", id, e.getMessage());
        }
        log.info("到料计划存档已删除 id={} name={}", id, removedName);
        return removedName;
    }

    /** 该存档是否允许此人查看（管理员、上传人、或在采购名单里）。 */
    public static boolean canView(Map<String, Object> entry, String viewer, boolean admin) {
        if (admin) {
            return true;
        }
        if (entry == null) {
            return false;
        }
        String me = ArrivalPlanArchiveFilter.plainName(viewer);
        if (me.isEmpty()) {
            return false;
        }
        String uploader = str(entry.get("uploadedBy"));
        if (!uploader.isEmpty()
                && ArrivalPlanArchiveFilter.plainName(uploader).equalsIgnoreCase(me)) {
            return true;
        }
        Object ownersRaw = entry.get("owners");
        if (!(ownersRaw instanceof List)) {
            return false;
        }
        for (Object o : (List<?>) ownersRaw) {
            if (ArrivalPlanArchiveFilter.plainName(str(o)).equalsIgnoreCase(me)) {
                return true;
            }
        }
        return false;
    }

    /** 单条元信息（含该人能否查看）。 */
    public synchronized Map<String, Object> findItem(String id) {
        if (!isSafeId(id)) {
            return null;
        }
        Map<String, Object> entry = find(id);
        return entry == null ? null : toItem(entry);
    }

    /** 索引里的原始条目（含 owners），供权限判断。 */
    public synchronized Map<String, Object> findRaw(String id) {
        if (!isSafeId(id)) {
            return null;
        }
        return find(id);
    }

    // ── 内部工具 ──────────────────────────────────────────

    private ArchiveFile readInternal(String id, boolean includeEntry) throws IOException {
        if (!isSafeId(id)) {
            throw new IllegalArgumentException("存档 id 不合法");
        }
        Map<String, Object> entry = find(id);
        if (entry == null) {
            throw new FileNotFoundException("存档不存在或已被删除");
        }
        Path path = baseDir().resolve(id + ".xlsx");
        if (!Files.isRegularFile(path)) {
            throw new FileNotFoundException("存档文件已丢失，请重新上传");
        }
        ArchiveFile f = new ArchiveFile();
        f.setData(Files.readAllBytes(path));
        f.setFileName(str(entry.get("fileName")));
        try {
            f.setMasterLastModifiedMs(
                    Files.getLastModifiedTime(path).toMillis());
        } catch (IOException ignore) {
            f.setMasterLastModifiedMs(0L);
        }
        if (includeEntry) {
            f.setEntry(entry);
        }
        return f;
    }

    /** 主 xlsx 最后修改时间（用于判断个人视图缓存是否过期）。 */
    public long masterLastModifiedMs(String id) throws IOException {
        if (!isSafeId(id)) {
            throw new IllegalArgumentException("存档 id 不合法");
        }
        Path path = baseDir().resolve(id + ".xlsx");
        if (!Files.isRegularFile(path)) {
            throw new FileNotFoundException("存档文件已丢失，请重新上传");
        }
        return Files.getLastModifiedTime(path).toMillis();
    }

    private Map<String, Object> find(String id) {
        for (Map<String, Object> entry : readIndex()) {
            if (entry != null && id.equals(str(entry.get("id")))) {
                return entry;
            }
        }
        return null;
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
            log.warn("到料计划存档索引解析失败，按空索引处理: {}", e.getMessage());
            return new ArrayList<Map<String, Object>>();
        }
    }

    private void writeIndex(List<Map<String, Object>> index) throws IOException {
        Files.createDirectories(baseDir());
        Path tmp = baseDir().resolve(INDEX_NAME + ".tmp");
        objectMapper.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), index);
        Files.move(tmp, indexFile(), StandardCopyOption.REPLACE_EXISTING);
    }

    /** 超出上限时丢弃最旧条目并删文件。 */
    private void trim(List<Map<String, Object>> index) {
        while (index.size() > MAX_KEEP) {
            Map<String, Object> dropped = index.remove(index.size() - 1);
            if (dropped == null) {
                continue;
            }
            String id = str(dropped.get("id"));
            if (!isSafeId(id)) {
                continue;
            }
            try {
                Files.deleteIfExists(baseDir().resolve(id + ".xlsx"));
            } catch (IOException e) {
                log.warn("清理旧的到料计划存档失败 id={}: {}", id, e.getMessage());
            }
        }
    }

    private static Map<String, Object> toItem(Map<String, Object> entry) {
        Map<String, Object> item = new LinkedHashMap<String, Object>();
        long size = toLong(entry.get("size"));
        item.put("id", str(entry.get("id")));
        item.put("fileName", str(entry.get("fileName")));
        item.put("size", size);
        item.put("sizeText", sizeText(size));
        item.put("uploadedAt", str(entry.get("uploadedAt")));
        item.put("uploadedBy", str(entry.get("uploadedBy")));
        item.put("owners",
                entry.get("owners") == null ? new ArrayList<String>() : entry.get("owners"));
        item.put("summaryOwners",
                entry.get("summaryOwners") == null ? new ArrayList<String>() : entry.get("summaryOwners"));
        item.put("sheetNames",
                entry.get("sheetNames") == null ? new ArrayList<String>() : entry.get("sheetNames"));
        return item;
    }

    private static String sanitizeFileName(String original) {
        String name = original == null ? "" : original.trim()
                .replace("\\", "_")
                .replace("/", "_")
                .replace("\r", "_")
                .replace("\n", "_")
                .replace("\t", "_");
        return name.isEmpty() ? "到料计划.xlsx" : name;
    }

    private static String sizeText(long bytes) {
        if (bytes <= 0) {
            return "—";
        }
        if (bytes < 1024) {
            return bytes + " B";
        }
        double kb = bytes / 1024.0;
        if (kb < 1024) {
            return String.format(Locale.ROOT, "%.1f KB", kb);
        }
        return String.format(Locale.ROOT, "%.1f MB", kb / 1024.0);
    }

    private static long toLong(Object raw) {
        if (raw instanceof Number) {
            return ((Number) raw).longValue();
        }
        try {
            return Long.parseLong(str(raw));
        } catch (Exception e) {
            return 0L;
        }
    }

    private static String str(Object raw) {
        return raw == null ? "" : String.valueOf(raw).trim();
    }

    /** 读取结果：字节 + 原文件名 + 索引条目。 */
    public static class ArchiveFile {
        private byte[] data;
        private String fileName;
        private Map<String, Object> entry;
        private long masterLastModifiedMs;

        public byte[] getData() {
            return data;
        }

        public void setData(byte[] data) {
            this.data = data;
        }

        public String getFileName() {
            return fileName;
        }

        public void setFileName(String fileName) {
            this.fileName = fileName;
        }

        public long getMasterLastModifiedMs() {
            return masterLastModifiedMs;
        }

        public void setMasterLastModifiedMs(long masterLastModifiedMs) {
            this.masterLastModifiedMs = masterLastModifiedMs;
        }

        public Map<String, Object> getEntry() {
            return entry;
        }

        public void setEntry(Map<String, Object> entry) {
            this.entry = entry;
        }
    }
}