package com.poi.service.impl;

import com.poi.service.DemandPlanPageManualService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * 将首图、pptx 写入配置目录；固定 pptx 文件名 manual.pptx，首图为 cover.&lt;ext&gt;（上传时替换旧首图）
 */
@Slf4j
@Service
public class DemandPlanPageManualServiceImpl implements DemandPlanPageManualService {

    private static final String PPTX_NAME = "manual.pptx";
    private static final String PPTX_FILENAME_META = "manual.filename.txt";

    @Value("${demand-plan.page-manual.directory:./data/demand-plan-page-manual}")
    private String directory;

    private Path baseDir() {
        return Paths.get(directory).toAbsolutePath().normalize();
    }

    private void ensureBaseDir() throws IOException {
        Files.createDirectories(baseDir());
    }

    private Optional<Path> findCoverPath() throws IOException {
        Path dir = baseDir();
        if (!Files.isDirectory(dir)) {
            return Optional.empty();
        }
        try (Stream<Path> stream = Files.list(dir)) {
            return stream
                    .filter(Files::isRegularFile)
                    .map(Path::getFileName)
                    .map(Path::toString)
                    .filter(n -> {
                        String lower = n.toLowerCase(Locale.ROOT);
                        return lower.startsWith("cover.") && !lower.endsWith(".tmp");
                    })
                    .map(dir::resolve)
                    .findFirst();
        }
    }

    private Path pptxPath() {
        return baseDir().resolve(PPTX_NAME);
    }

    private Path pptxFilenameMetaPath() {
        return baseDir().resolve(PPTX_FILENAME_META);
    }

    private String sanitizePptxFileName(String original) {
        String fallback = "demand-plan-page-manual.pptx";
        if (original == null || original.trim().isEmpty()) {
            return fallback;
        }
        String name = original.trim()
                .replace("\\", "_")
                .replace("/", "_")
                .replace("\r", "_")
                .replace("\n", "_")
                .replace("\t", "_");
        if (!name.toLowerCase(Locale.ROOT).endsWith(".pptx")) {
            name = name + ".pptx";
        }
        return name.isEmpty() ? fallback : name;
    }

    private String imageExtFromOriginal(String originalFilename) {
        if (originalFilename == null) {
            return "png";
        }
        String n = originalFilename.toLowerCase(Locale.ROOT);
        if (n.endsWith(".jpeg")) {
            return "jpeg";
        }
        if (n.endsWith(".jpg")) {
            return "jpg";
        }
        if (n.endsWith(".png")) {
            return "png";
        }
        if (n.endsWith(".gif")) {
            return "gif";
        }
        if (n.endsWith(".webp")) {
            return "webp";
        }
        return "png";
    }

    private String contentTypeForCover(Path coverPath) {
        String name = coverPath.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".png")) {
            return "image/png";
        }
        if (name.endsWith(".jpg") || name.endsWith(".jpeg")) {
            return "image/jpeg";
        }
        if (name.endsWith(".gif")) {
            return "image/gif";
        }
        if (name.endsWith(".webp")) {
            return "image/webp";
        }
        return "application/octet-stream";
    }

    @Override
    public Map<String, Object> getMeta() throws Exception {
        Map<String, Object> m = new LinkedHashMap<>();
        boolean cover = hasCover();
        boolean pptx = hasPptx();
        m.put("hasCover", cover);
        m.put("hasPptx", pptx);
        m.put("version", computeVersion(cover, pptx));
        return m;
    }

    private long computeVersion(boolean hasCover, boolean hasPptx) throws IOException {
        long v = 0L;
        if (hasCover) {
            Optional<Path> cp = findCoverPath();
            if (cp.isPresent()) {
                v = Math.max(v, Files.getLastModifiedTime(cp.get()).toMillis());
            }
        }
        if (hasPptx) {
            Path pp = pptxPath();
            if (Files.isRegularFile(pp)) {
                v = Math.max(v, Files.getLastModifiedTime(pp).toMillis());
            }
        }
        return v;
    }

    @Override
    public boolean hasCover() throws Exception {
        return findCoverPath().isPresent();
    }

    @Override
    public boolean hasPptx() throws Exception {
        Path p = pptxPath();
        return Files.isRegularFile(p);
    }

    @Override
    public Map<String, Object> saveCover(MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("文件不能为空");
        }
        String ct = file.getContentType();
        if (ct == null || !ct.startsWith("image/")) {
            throw new IllegalArgumentException("首图仅支持图片文件");
        }
        if (file.getSize() > 20 * 1024 * 1024L) {
            throw new IllegalArgumentException("首图大小不能超过 20MB");
        }
        ensureBaseDir();
        deleteExistingCovers();
        String ext = imageExtFromOriginal(file.getOriginalFilename());
        Path target = baseDir().resolve("cover." + ext);
        Path tmp = baseDir().resolve("cover." + ext + ".tmp");
        try (InputStream in = file.getInputStream()) {
            Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
        }
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        log.info("页面说明书首图已保存: {}", target);
        return getMeta();
    }

    private void deleteExistingCovers() throws IOException {
        Path dir = baseDir();
        if (!Files.isDirectory(dir)) {
            return;
        }
        List<Path> toDelete;
        try (Stream<Path> stream = Files.list(dir)) {
            toDelete = stream
                    .filter(Files::isRegularFile)
                    .filter(p -> {
                        String n = p.getFileName().toString().toLowerCase(Locale.ROOT);
                        return n.startsWith("cover.");
                    })
                    .collect(Collectors.toList());
        }
        for (Path p : toDelete) {
            try {
                Files.deleteIfExists(p);
            } catch (IOException e) {
                log.warn("删除旧首图失败: {}", p, e);
            }
        }
    }

    @Override
    public Map<String, Object> savePptx(MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("文件不能为空");
        }
        String name = file.getOriginalFilename();
        if (name == null || !name.toLowerCase(Locale.ROOT).endsWith(".pptx")) {
            throw new IllegalArgumentException("仅支持 .pptx 文件");
        }
        if (file.getSize() > 50 * 1024 * 1024L) {
            throw new IllegalArgumentException("pptx 大小不能超过 50MB");
        }
        ensureBaseDir();
        Path target = pptxPath();
        Path tmp = baseDir().resolve(PPTX_NAME + ".tmp");
        try (InputStream in = file.getInputStream()) {
            Files.copy(in, tmp, StandardCopyOption.REPLACE_EXISTING);
        }
        Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
        Files.writeString(pptxFilenameMetaPath(), sanitizePptxFileName(name));
        log.info("页面说明书 pptx 已保存: {}", target);
        return getMeta();
    }

    @Override
    public byte[] readCoverBytes() throws Exception {
        Optional<Path> p = findCoverPath();
        if (p.isEmpty()) {
            throw new java.io.FileNotFoundException("暂无首图");
        }
        return Files.readAllBytes(p.get());
    }

    @Override
    public String getCoverContentType() throws Exception {
        Optional<Path> p = findCoverPath();
        if (p.isEmpty()) {
            return "application/octet-stream";
        }
        return contentTypeForCover(p.get());
    }

    @Override
    public byte[] readPptxBytes() throws Exception {
        Path p = pptxPath();
        if (!Files.isRegularFile(p)) {
            throw new java.io.FileNotFoundException("暂无 pptx");
        }
        return Files.readAllBytes(p);
    }

    @Override
    public String getPptxFileName() throws Exception {
        Path meta = pptxFilenameMetaPath();
        if (Files.isRegularFile(meta)) {
            String n = Files.readString(meta).trim();
            if (!n.isEmpty()) {
                return sanitizePptxFileName(n);
            }
        }
        return "demand-plan-page-manual.pptx";
    }
}
