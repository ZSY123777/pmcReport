package com.pva.bottleneck;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 按人员保存瓶颈上传原 Excel，供导出时还原投产计划/BOM清单公式。
 *
 * <p>命名：{@code 用户目录/用户名_时间戳.xlsx}，用户目录由「安全用户名 + 哈希」组成。
 * 同一人只保留最新一份：再次导入写新文件后删除旧文件；不同人即使原始文件名相同也不会冲突。</p>
 */
public final class BnProdPlanOriginalStore {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS");
    private static final int MAX_SAFE_NAME = 40;

    private BnProdPlanOriginalStore() {
    }

    public static void save(String user, byte[] bytes, String originalName) {
        if (user == null || user.trim().isEmpty() || bytes == null || bytes.length == 0) {
            return;
        }
        try {
            Path dir = userDir(user);
            Files.createDirectories(dir);
            String ext = originalName != null && originalName.toLowerCase().endsWith(".xls")
                    && !originalName.toLowerCase().endsWith(".xlsx") ? ".xls" : ".xlsx";
            String fileName = safeName(user) + "_" + STAMP.format(LocalDateTime.now()) + ext;
            Path target = dir.resolve(fileName);
            Files.write(target, bytes);
            deleteOtherFiles(dir, target);
        } catch (Exception ignored) {
            // 原文件保存失败不阻断导入
        }
    }

    static Path file(String user) {
        if (user == null || user.trim().isEmpty()) {
            return null;
        }
        try {
            Path dir = userDir(user);
            if (!Files.isDirectory(dir)) {
                return null;
            }
            Path latest = null;
            FileTime latestTime = null;
            String prefix = safeName(user) + "_";
            try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
                for (Path p : stream) {
                    if (!Files.isRegularFile(p) || !isWorkbook(p)
                            || !p.getFileName().toString().startsWith(prefix)) {
                        continue;
                    }
                    FileTime time = Files.getLastModifiedTime(p);
                    if (latest == null || time.compareTo(latestTime) > 0) {
                        latest = p;
                        latestTime = time;
                    }
                }
            }
            return latest;
        } catch (Exception ex) {
            return null;
        }
    }

    /** 只保留本次写入的文件，保证每人只有一份原件。 */
    private static void deleteOtherFiles(Path dir, Path keep) throws IOException {
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(dir)) {
            for (Path p : stream) {
                if (!Files.isRegularFile(p) || p.equals(keep)) {
                    continue;
                }
                String name = p.getFileName().toString();
                if (isWorkbook(p) || "original.meta".equals(name)) {
                    Files.deleteIfExists(p);
                }
            }
        }
    }

    private static boolean isWorkbook(Path p) {
        String name = p.getFileName().toString().toLowerCase();
        return name.endsWith(".xlsx") || name.endsWith(".xls");
    }

    private static String safeName(String user) {
        String safe = user.trim().replaceAll("[^a-zA-Z0-9._\\-\u4e00-\u9fff]", "_");
        if (safe.isEmpty()) {
            safe = "user";
        }
        if (safe.length() > MAX_SAFE_NAME) {
            safe = safe.substring(0, MAX_SAFE_NAME);
        }
        return safe;
    }

    /** 目录名带用户名哈希，避免不同用户名清洗后撞到同一目录。 */
    private static Path userDir(String user) {
        String safe = safeName(user);
        return Paths.get("./data/bottleneck-upload", safe + "_" + shortHash(user.trim()))
                .toAbsolutePath().normalize();
    }

    private static String shortHash(String text) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(text.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 8 && i < bytes.length; i++) {
                sb.append(String.format("%02x", bytes[i]));
            }
            return sb.toString();
        } catch (Exception ex) {
            return Integer.toHexString(text.hashCode());
        }
    }
}