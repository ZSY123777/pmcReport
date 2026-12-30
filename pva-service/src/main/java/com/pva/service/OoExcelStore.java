package com.pva.service;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * Excel 在线编辑的原样存档。
 *
 * <p>和到料计划存档分开：这里整本工作簿进出 ONLYOFFICE，不按采购裁行、不合并。
 * 索引在 {@code index.json}，文件是 {@code {id}.xlsx}。</p>
 */
@Slf4j
@Service
public class OoExcelStore {

    private static final String INDEX_NAME = "index.json";
    private static final int MAX_KEEP = 60;
    private static final int MAX_VERSIONS = 5;
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Value("${pva.oo-excel.directory:./data/oo-excel}")
    private String directory;

    @Value("${pva.oo-excel.max-size-mb:120}")
    private int maxSizeMb;

    private final ObjectMapper objectMapper = new ObjectMapper();

    private Path baseDir() {
        return Paths.get(directory).toAbsolutePath().normalize();
    }

    private Path indexFile() {
        return baseDir().resolve(INDEX_NAME);
    }

    private Path filePath(String id) {
        return baseDir().resolve(id + ".xlsx");
    }

    /** 新的在前。 */
    public synchronized List<Map<String, Object>> list() {
        List<Map<String, Object>> result = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> entry : readIndex()) {
            if (entry == null || !isSafeId(str(entry.get("id")))) {
                continue;
            }
            if (hiddenKind(str(entry.get("kind")))) {
                continue;
            }
            result.add(toItem(entry));
        }
        return result;
    }

    public synchronized Map<String, Object> findRaw(String id) {
        if (!isSafeId(id)) {
            return null;
        }
        return find(id);
    }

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
            Files.move(tmp, filePath(id), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            Files.deleteIfExists(tmp);
            throw e;
        }

        Map<String, Object> entry = new LinkedHashMap<String, Object>();
        entry.put("id", id);
        entry.put("fileName", sanitizeFileName(original));
        entry.put("size", data.length);
        entry.put("sheetCount", countSheets(data));
        entry.put("uploadedAt", LocalDateTime.now().format(TS));
        entry.put("updatedAt", "");
        entry.put("uploadedBy", StringUtils.hasText(uploader) ? uploader.trim() : "");
        entry.put("revision", 1);

        List<Map<String, Object>> index = readIndex();
        index.add(0, entry);
        trim(index);
        writeIndex(index);
        log.info("Excel 在线编辑已存档 id={} name={} size={} by={}",
                id, entry.get("fileName"), data.length, uploader);
        return toItem(entry);
    }

    /** 项目信息在线表。和「Excel 在线编辑」列表分开，不进那边的 60 份上限。 */
    public synchronized Map<String, Object> saveBytes(byte[] data, String fileName, String uploader, String kind)
            throws IOException {
        if (data == null || data.length < 4) {
            throw new IllegalArgumentException("文件不能为空");
        }
        ArrivalPlanArchiveFilter.requireExcelName(fileName);
        long maxBytes = Math.max(1, maxSizeMb) * 1024L * 1024L;
        if (data.length > maxBytes) {
            throw new IllegalArgumentException("文件大小不能超过 " + maxSizeMb + "MB");
        }
        ArrivalPlanArchiveFilter.requireZip(data);
        Files.createDirectories(baseDir());
        String id = UUID.randomUUID().toString().replace("-", "");
        Files.write(filePath(id), data);

        Map<String, Object> entry = new LinkedHashMap<String, Object>();
        entry.put("id", id);
        entry.put("fileName", sanitizeFileName(fileName));
        entry.put("size", data.length);
        entry.put("sheetCount", countSheets(data));
        entry.put("uploadedAt", LocalDateTime.now().format(TS));
        entry.put("updatedAt", "");
        entry.put("uploadedBy", StringUtils.hasText(uploader) ? uploader.trim() : "");
        entry.put("revision", 1);
        entry.put("kind", kind == null ? "" : kind);

        List<Map<String, Object>> index = readIndex();
        index.add(0, entry);
        trim(index);
        writeIndex(index);
        log.info("项目信息在线表已存档 id={} name={} size={} by={}",
                id, entry.get("fileName"), data.length, uploader);
        return toItem(entry);
    }

    public synchronized StoredFile read(String id) throws IOException {
        if (!isSafeId(id)) {
            throw new IllegalArgumentException("文件 id 不合法");
        }
        Map<String, Object> entry = find(id);
        if (entry == null) {
            throw new FileNotFoundException("文件不存在或已被删除");
        }
        Path path = filePath(id);
        if (!Files.isRegularFile(path)) {
            throw new FileNotFoundException("文件已丢失，请重新上传");
        }
        StoredFile out = new StoredFile();
        out.setData(Files.readAllBytes(path));
        out.setFileName(str(entry.get("fileName")));
        out.setEntry(entry);
        return out;
    }

    /**
     * 用编辑器回传的整本覆盖当前文件，并留一份备份。
     *
     * @return 新的 revision
     */
    public synchronized int replace(String id, byte[] data) throws IOException {
        if (!isSafeId(id)) {
            throw new IllegalArgumentException("文件 id 不合法");
        }
        if (data == null || data.length < 4) {
            throw new IOException("回传文件为空");
        }
        ArrivalPlanArchiveFilter.requireZip(data);
        List<Map<String, Object>> index = readIndex();
        Map<String, Object> entry = null;
        for (Map<String, Object> row : index) {
            if (row != null && id.equals(str(row.get("id")))) {
                entry = row;
                break;
            }
        }
        if (entry == null) {
            throw new FileNotFoundException("文件不存在或已被删除");
        }
        Path path = filePath(id);
        if (Files.isRegularFile(path)) {
            backup(id, path);
        }
        Path tmp = baseDir().resolve(id + ".xlsx.saving");
        Files.write(tmp, data);
        Files.move(tmp, path, StandardCopyOption.REPLACE_EXISTING);
        int revision = toInt(entry.get("revision"), 1) + 1;
        entry.put("revision", revision);
        entry.put("size", data.length);
        entry.put("sheetCount", countSheets(data));
        entry.put("updatedAt", LocalDateTime.now().format(TS));
        writeIndex(index);
        log.info("Excel 在线编辑已回写 id={} revision={} size={}", id, revision, data.length);
        return revision;
    }

    public synchronized String delete(String id) throws IOException {
        if (!isSafeId(id)) {
            throw new IllegalArgumentException("文件 id 不合法");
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
            throw new FileNotFoundException("文件不存在或已被删除");
        }
        writeIndex(index);
        Files.deleteIfExists(filePath(id));
        Path versions = baseDir().resolve("versions");
        if (Files.isDirectory(versions)) {
            List<Path> doomed = new ArrayList<Path>();
            try (java.util.stream.Stream<Path> stream = Files.list(versions)) {
                stream.filter(p -> p.getFileName().toString().startsWith(id + "-"))
                        .forEach(doomed::add);
            }
            for (Path p : doomed) {
                try {
                    Files.deleteIfExists(p);
                } catch (IOException ignore) {
                    /* 备份删不掉不影响主文件已删 */
                }
            }
        }
        log.info("Excel 在线编辑已删除 id={} name={}", id, removedName);
        return removedName;
    }

    private void backup(String id, Path path) {
        try {
            Path versions = baseDir().resolve("versions");
            Files.createDirectories(versions);
            Path dest = versions.resolve(id + "-" + System.currentTimeMillis() + ".xlsx");
            Files.copy(path, dest, StandardCopyOption.REPLACE_EXISTING);
            List<Path> mine = new ArrayList<Path>();
            try (java.util.stream.Stream<Path> stream = Files.list(versions)) {
                stream.filter(p -> p.getFileName().toString().startsWith(id + "-"))
                        .forEach(mine::add);
            }
            mine.sort(Comparator.comparing(p -> p.getFileName().toString()));
            while (mine.size() > MAX_VERSIONS) {
                Files.deleteIfExists(mine.remove(0));
            }
        } catch (IOException e) {
            log.warn("Excel 在线编辑备份失败 id={}: {}", id, e.getMessage());
        }
    }

    /** 项目信息、交付达成率的临时打开文件，不进「Excel 在线编辑」列表。 */
    public synchronized Map<String, Object> saveHiddenBytes(byte[] data, String fileName, String uploader, String kind)
            throws IOException {
        return saveBytes(data, fileName, uploader, kind);
    }

    private void trim(List<Map<String, Object>> index) {
        dropOldest(index, "mps-suite", 20, true);
        dropOldest(index, "delivery-rate", 20, true);
        dropOldestListed(index, MAX_KEEP);
    }

    private static boolean hiddenKind(String kind) {
        return "mps-suite".equals(kind) || "delivery-rate".equals(kind);
    }

    /** 只裁「Excel 在线编辑」列表里的文件，临时打开文件另计。 */
    private void dropOldestListed(List<Map<String, Object>> index, int max) {
        int count = 0;
        for (Map<String, Object> row : index) {
            if (row != null && !hiddenKind(str(row.get("kind")))) {
                count++;
            }
        }
        while (count > max) {
            boolean removed = false;
            for (int i = index.size() - 1; i >= 0; i--) {
                Map<String, Object> row = index.get(i);
                if (row == null) {
                    index.remove(i);
                    continue;
                }
                if (hiddenKind(str(row.get("kind")))) {
                    continue;
                }
                index.remove(i);
                count--;
                removed = true;
                String id = str(row.get("id"));
                if (isSafeId(id)) {
                    try {
                        Files.deleteIfExists(filePath(id));
                    } catch (IOException e) {
                        log.warn("清理旧 Excel 失败 id={}: {}", id, e.getMessage());
                    }
                }
                break;
            }
            if (!removed) {
                break;
            }
        }
    }

    /** matchKind 为真时只裁这种 kind；为假时裁除此之外的。 */
    private void dropOldest(List<Map<String, Object>> index, String kind, int max, boolean matchKind) {
        int count = 0;
        for (Map<String, Object> row : index) {
            if (row != null && matchKind == kind.equals(str(row.get("kind")))) {
                count++;
            }
        }
        while (count > max) {
            boolean removed = false;
            for (int i = index.size() - 1; i >= 0; i--) {
                Map<String, Object> row = index.get(i);
                if (row == null) {
                    index.remove(i);
                    continue;
                }
                if (matchKind != kind.equals(str(row.get("kind")))) {
                    continue;
                }
                index.remove(i);
                count--;
                removed = true;
                String id = str(row.get("id"));
                if (isSafeId(id)) {
                    try {
                        Files.deleteIfExists(filePath(id));
                    } catch (IOException e) {
                        log.warn("清理旧 Excel 失败 id={}: {}", id, e.getMessage());
                    }
                }
                break;
            }
            if (!removed) {
                break;
            }
        }
    }

    private Map<String, Object> toItem(Map<String, Object> entry) {
        Map<String, Object> item = new LinkedHashMap<String, Object>();
        item.put("id", str(entry.get("id")));
        item.put("fileName", str(entry.get("fileName")));
        long size = toLong(entry.get("size"));
        item.put("size", size);
        item.put("sizeText", sizeText(size));
        item.put("sheetCount", toInt(entry.get("sheetCount"), 0));
        item.put("uploadedAt", str(entry.get("uploadedAt")));
        item.put("updatedAt", str(entry.get("updatedAt")));
        item.put("uploadedBy", str(entry.get("uploadedBy")));
        item.put("revision", toInt(entry.get("revision"), 1));
        item.put("canManage", true);
        return item;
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
            log.warn("Excel 在线编辑索引解析失败，按空索引处理: {}", e.getMessage());
            return new ArrayList<Map<String, Object>>();
        }
    }

    private void writeIndex(List<Map<String, Object>> index) throws IOException {
        Files.createDirectories(baseDir());
        Path tmp = baseDir().resolve(INDEX_NAME + ".tmp");
        objectMapper.writerWithDefaultPrettyPrinter().writeValue(tmp.toFile(), index);
        Files.move(tmp, indexFile(), StandardCopyOption.REPLACE_EXISTING);
    }

    private Map<String, Object> find(String id) {
        for (Map<String, Object> entry : readIndex()) {
            if (entry != null && id.equals(str(entry.get("id")))) {
                return entry;
            }
        }
        return null;
    }

    static boolean isSafeId(String id) {
        return id != null && id.matches("[0-9a-fA-F]{32}");
    }

    private static int countSheets(byte[] data) {
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(data))) {
            ZipEntry entry;
            while ((entry = zin.getNextEntry()) != null) {
                if (!"xl/workbook.xml".equals(entry.getName())) {
                    continue;
                }
                byte[] xml = readAll(zin);
                String text = new String(xml, StandardCharsets.UTF_8);
                int n = 0;
                int i = 0;
                while ((i = text.indexOf("<sheet ", i)) >= 0) {
                    n++;
                    i += 7;
                }
                return n;
            }
        } catch (Exception ignore) {
            return 0;
        }
        return 0;
    }

    private static byte[] readAll(InputStream in) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) > 0) {
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private static String sanitizeFileName(String name) {
        String n = name == null ? "" : name.replace('\\', '/');
        int slash = n.lastIndexOf('/');
        if (slash >= 0) {
            n = n.substring(slash + 1);
        }
        n = n.replaceAll("[\\r\\n\\t]", " ").trim();
        if (n.isEmpty()) {
            return "workbook.xlsx";
        }
        if (n.length() > 180) {
            n = n.substring(n.length() - 180);
        }
        return n;
    }

    private static String sizeText(long size) {
        if (size < 1024) {
            return size + " B";
        }
        if (size < 1024L * 1024L) {
            return String.format(Locale.ROOT, "%.1f KB", size / 1024.0);
        }
        return String.format(Locale.ROOT, "%.1f MB", size / 1024.0 / 1024.0);
    }

    private static String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private static int toInt(Object o, int def) {
        if (o instanceof Number) {
            return ((Number) o).intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(o).trim());
        } catch (Exception e) {
            return def;
        }
    }

    private static long toLong(Object o) {
        if (o instanceof Number) {
            return ((Number) o).longValue();
        }
        try {
            return Long.parseLong(String.valueOf(o).trim());
        } catch (Exception e) {
            return 0L;
        }
    }

    @Data
    public static class StoredFile {
        private byte[] data;
        private String fileName;
        private Map<String, Object> entry;
    }
}
