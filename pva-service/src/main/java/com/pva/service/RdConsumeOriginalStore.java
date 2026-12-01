package com.pva.service;

import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * 研发物料消耗上传的原文件。按版本号覆盖，供月度物耗来取。
 */
@Service
public class RdConsumeOriginalStore {

    public static final class Saved {
        public final String fileName;
        public final byte[] bytes;

        Saved(String fileName, byte[] bytes) {
            this.fileName = fileName;
            this.bytes = bytes;
        }
    }

    public void save(String versionNo, String fileName, Path source) throws IOException {
        String version = requireVersion(versionNo);
        Path dir = directory();
        Files.createDirectories(dir);
        String safeName = baseName(fileName);
        String ext = extensionOf(safeName);
        Files.deleteIfExists(dir.resolve(version + ".xlsx"));
        Files.deleteIfExists(dir.resolve(version + ".xlsm"));
        Files.deleteIfExists(dir.resolve(version + ".xls"));
        Files.copy(source, dir.resolve(version + ext), StandardCopyOption.REPLACE_EXISTING);
        Files.write(dir.resolve(version + ".name"), safeName.getBytes(StandardCharsets.UTF_8));
    }

    /** 只读上传时记下的文件名，不把整份 Excel 读进内存。 */
    public String fileName(String versionNo) {
        try {
            String version = requireVersion(versionNo);
            Path nameFile = directory().resolve(version + ".name");
            if (!Files.isRegularFile(nameFile)) {
                return "";
            }
            String name = new String(Files.readAllBytes(nameFile), StandardCharsets.UTF_8).trim();
            return name;
        } catch (Exception e) {
            return "";
        }
    }

    public Saved load(String versionNo) throws IOException {
        String version = requireVersion(versionNo);
        Path dir = directory();
        Path file = firstExisting(dir.resolve(version + ".xlsx"),
                dir.resolve(version + ".xlsm"),
                dir.resolve(version + ".xls"));
        if (file == null) {
            return null;
        }
        Path nameFile = dir.resolve(version + ".name");
        String fileName = Files.isRegularFile(nameFile)
                ? new String(Files.readAllBytes(nameFile), StandardCharsets.UTF_8).trim()
                : file.getFileName().toString();
        if (fileName.isEmpty()) {
            fileName = file.getFileName().toString();
        }
        return new Saved(fileName, Files.readAllBytes(file));
    }

    private static Path firstExisting(Path... paths) {
        for (Path path : paths) {
            if (Files.isRegularFile(path) && path.toFile().length() > 0) {
                return path;
            }
        }
        return null;
    }

    static String requireVersion(String versionNo) {
        String version = versionNo == null ? "" : versionNo.trim();
        if (!version.matches("\\d{6}")) {
            throw new IllegalArgumentException("版本号须为 YYYYMM");
        }
        return version;
    }

    static String baseName(String fileName) {
        String name = fileName == null ? "" : fileName.trim();
        int slash = Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\'));
        if (slash >= 0) {
            name = name.substring(slash + 1);
        }
        if (name.isEmpty()) {
            return "研发物料消耗.xlsx";
        }
        return name;
    }

    private static String extensionOf(String fileName) {
        String lower = fileName.toLowerCase();
        if (lower.endsWith(".xlsm")) {
            return ".xlsm";
        }
        if (lower.endsWith(".xls") && !lower.endsWith(".xlsx")) {
            return ".xls";
        }
        return ".xlsx";
    }

    private static Path directory() {
        return Path.of(System.getProperty("user.dir"), "data", "rd-consume");
    }
}
