package com.pva.portal;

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

/**
 * 组织人才盘点 · PPT 资料库。
 *
 * 上传的 pptx 落盘到配置目录，索引写 index.json（id / 原名 / 大小 / 上传人 / 时间），
 * 前端按 id 拉原始字节用 @vue-office/pptx 在线预览，不依赖 Office、不调用第三方转换服务。
 *
 * 只保留最近 MAX_KEEP 份，超出自动清理最旧文件，避免目录无限增长。
 */
@Slf4j
@Service
public class TalentPptStore {

    private static final String INDEX_NAME = "index.json";
    private static final int MAX_KEEP = 30;
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 存放目录（可用 talent-ppt.directory 覆盖） */
    @Value("${pva.talent-ppt.directory:./data/talent-ppt}")
    private String directory;

    /** 单个文件上限（MB） */
    @Value("${pva.talent-ppt.max-size-mb:100}")
    private int maxSizeMb;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private Path baseDir() {
        return Paths.get(directory).toAbsolutePath().normalize();
    }

    private Path indexFile() {
        return baseDir().resolve(INDEX_NAME);
    }

    /** 列表：新的在前 */
    public synchronized List<Map<String, Object>> list() {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> entry : readIndex()) {
            if (entry == null) {
                continue;
            }
            String id = str(entry.get("id"));
            if (!isSafeId(id)) {
                continue;
            }
            result.add(toItem(entry));
        }
        return result;
    }

    /** 上传一份 pptx，返回新条目的元信息 */
    public synchronized Map<String, Object> save(MultipartFile file, String uploader) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("文件不能为空");
        }
        String original = file.getOriginalFilename();
        if (original == null || !original.toLowerCase(Locale.ROOT).endsWith(".pptx")) {
            throw new IllegalArgumentException("仅支持 .pptx 文件（旧版 .ppt 请先用 PowerPoint 另存为 .pptx）");
        }
        long maxBytes = Math.max(1, maxSizeMb) * 1024L * 1024L;
        if (file.getSize() > maxBytes) {
            throw new IllegalArgumentException("文件大小不能超过 " + maxSizeMb + "MB");
        }
        Files.createDirectories(baseDir());
        String id = UUID.randomUUID().toString().replace("-", "");
        Path tmp = baseDir().resolve(id + ".pptx.tmp");
        try (InputStream in = file.getInputStream()) {
            Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
        }
        try {
            requireOfficeOpenXml(tmp);
            Files.move(tmp, baseDir().resolve(id + ".pptx"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(tmp);
            throw e;
        }

        Map<String, Object> entry = new LinkedHashMap<>();
        entry.put("id", id);
        entry.put("fileName", sanitizeFileName(original));
        entry.put("size", file.getSize());
        entry.put("uploadedAt", LocalDateTime.now().format(TS));
        entry.put("uploadedBy", StringUtils.hasText(uploader) ? uploader.trim() : "");

        List<Map<String, Object>> index = readIndex();
        index.add(0, entry);
        trim(index);
        writeIndex(index);

        log.info("人才盘点 PPT 已保存 id={} name={} size={} by={}",
                id, entry.get("fileName"), file.getSize(), uploader);
        return toItem(entry);
    }

    /** 读取原始字节，供前端在线预览 / 下载 */
    public synchronized PptFile read(String id) throws IOException {
        if (!isSafeId(id)) {
            throw new IllegalArgumentException("PPT id 不合法");
        }
        Map<String, Object> entry = find(id);
        if (entry == null) {
            throw new FileNotFoundException("PPT 不存在或已被删除");
        }
        Path path = baseDir().resolve(id + ".pptx");
        if (!Files.isRegularFile(path)) {
            throw new FileNotFoundException("PPT 文件已丢失，请重新上传");
        }
        PptFile f = new PptFile();
        f.setData(Files.readAllBytes(path));
        f.setFileName(str(entry.get("fileName")));
        return f;
    }

    /** 原始 pptx 的磁盘路径（供转图片用）；不存在返回 null */
    public Path filePath(String id) {
        if (!isSafeId(id)) {
            return null;
        }
        Map<String, Object> entry = find(id);
        if (entry == null) {
            return null;
        }
        Path path = baseDir().resolve(id + ".pptx");
        return Files.isRegularFile(path) ? path : null;
    }

    /** 删除一份 pptx，返回被删的原文件名 */    public synchronized String delete(String id) throws IOException {
        if (!isSafeId(id)) {
            throw new IllegalArgumentException("PPT id 不合法");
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
            throw new FileNotFoundException("PPT 不存在或已被删除");
        }
        writeIndex(index);
        try {
            Files.deleteIfExists(baseDir().resolve(id + ".pptx"));
        } catch (IOException e) {
            log.warn("删除人才盘点 PPT 文件失败 id={}: {}", id, e.getMessage());
        }
        log.info("人才盘点 PPT 已删除 id={} name={}", id, removedName);
        return removedName;
    }

    // ── 内部工具 ──────────────────────────────────────────

    private Map<String, Object> find(String id) {
        for (Map<String, Object> entry : readIndex()) {
            if (entry != null && id.equals(str(entry.get("id")))) {
                return entry;
            }
        }
        return null;
    }

    /** 只接受 32 位十六进制 id，挡住 ../ 之类的路径穿越 */
    private static boolean isSafeId(String id) {
        return id != null && id.matches("[0-9a-fA-F]{32}");
    }

    /** OOXML 是 zip（PK 头）；拦下把 .ppt 直接改名的文件，避免预览整页空白 */
    private static void requireOfficeOpenXml(Path file) throws IOException {
        byte[] head = new byte[4];
        try (InputStream in = Files.newInputStream(file)) {
            int n = in.read(head);
            if (n < 4 || head[0] != 'P' || head[1] != 'K') {
                throw new IllegalArgumentException("文件不是有效的 .pptx（可能是旧版 .ppt 直接改名）");
            }
        }
    }

    private List<Map<String, Object>> readIndex() {
        Path f = indexFile();
        if (!Files.isRegularFile(f)) {
            return new ArrayList<>();
        }
        try {
            JavaType type = objectMapper.getTypeFactory().constructCollectionType(List.class, Map.class);
            List<Map<String, Object>> list = objectMapper.readValue(f.toFile(), type);
            return list == null ? new ArrayList<>() : list;
        } catch (Exception e) {
            log.warn("人才盘点 PPT 索引解析失败，按空索引处理: {}", e.getMessage());
            return new ArrayList<>();
        }
    }

    private void writeIndex(List<Map<String, Object>> index) throws IOException {
        Files.createDirectories(baseDir());
        Path tmp = baseDir().resolve(INDEX_NAME + ".tmp");
        objectMapper.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), index);
        Files.move(tmp, indexFile(), StandardCopyOption.REPLACE_EXISTING);
    }

    /** 超出上限时丢弃最旧条目并删文件 */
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
                Files.deleteIfExists(baseDir().resolve(id + ".pptx"));
            } catch (IOException e) {
                log.warn("清理旧的人才盘点 PPT 失败 id={}: {}", id, e.getMessage());
            }
        }
    }

    private static Map<String, Object> toItem(Map<String, Object> entry) {
        Map<String, Object> item = new LinkedHashMap<>();
        long size = toLong(entry.get("size"));
        item.put("id", str(entry.get("id")));
        item.put("fileName", str(entry.get("fileName")));
        item.put("size", size);
        item.put("sizeText", sizeText(size));
        item.put("uploadedAt", str(entry.get("uploadedAt")));
        item.put("uploadedBy", str(entry.get("uploadedBy")));
        return item;
    }

    private static String sanitizeFileName(String original) {
        String name = original == null ? "" : original.trim()
                .replace("\\", "_")
                .replace("/", "_")
                .replace("\r", "_")
                .replace("\n", "_")
                .replace("\t", "_");
        return name.isEmpty() ? "人才盘点.pptx" : name;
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

    /** 读取结果：原始字节 + 原文件名 */
    public static class PptFile {
        private byte[] data;
        private String fileName;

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
    }
}
