package com.pva.excel;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * 读取 Excel 原始字节。企业 DLP 环境下 Java 直读可能是加密包装，退回 python 助手读取。
 * 与 {@link com.pva.service.PvaImportService} 上传逻辑共用。
 */
public final class PvaExcelBytes {

    private static final Logger log = LoggerFactory.getLogger(PvaExcelBytes.class);

    private PvaExcelBytes() {
    }

    public static void requireExcelFileName(String name) {
        if (name == null || !name.toLowerCase().matches(".*\\.(xlsx|xlsm|xls)$")) {
            throw new IllegalArgumentException("只支持 .xlsx / .xlsm / .xls");
        }
    }

    public static void copyUploadToTemp(MultipartFile file, File tmp) throws IOException {
        try (InputStream in = file.getInputStream()) {
            Files.copy(in, tmp.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
        long expected = file.getSize();
        if (expected > 0 && tmp.length() != expected) {
            throw new IOException("上传文件复制不完整: expected=" + expected + " actual=" + tmp.length());
        }
    }

    /** 避免 Windows 用户短路径 Temp（如 EVA~1.ZHA）导致 POI 无法读 xlsx zip。 */
    public static File createImportTempFile(String originalName) throws IOException {
        String lower = originalName == null ? "" : originalName.toLowerCase();
        String suffix = lower.endsWith(".xls") && !lower.endsWith(".xlsm") ? ".xls" : ".xlsx";
        Path dir = Path.of("target", "import-tmp");
        if (!dir.isAbsolute()) {
            dir = Path.of(System.getProperty("user.dir")).resolve(dir);
        }
        Files.createDirectories(dir);
        return Files.createTempFile(dir, "pva-import-", suffix).toFile();
    }

    public static byte[] loadExcelBytes(Path sourcePath) throws IOException {
        byte[] data = readAllBytesReliable(sourcePath);
        if (!hasZipMagic(data)) {
            log.warn("Java 直读不是 zip，改用 python 读取: {}", sourcePath);
            data = readBytesViaPython(sourcePath);
        }
        if (!hasZipMagic(data)) {
            log.error("invalid excel zip magic path={} size={} head={}",
                    sourcePath, data.length, hexHead(data, 8));
            throw new IOException("Excel 不是有效的 xlsx/xlsm zip 包");
        }
        return data;
    }

    private static byte[] readAllBytesReliable(Path sourcePath) throws IOException {
        try (InputStream in = new FileInputStream(sourcePath.toFile())) {
            return in.readAllBytes();
        } catch (IOException fromFile) {
            log.warn("FileInputStream read failed for {}, fallback to NIO: {}", sourcePath, fromFile.getMessage());
            return Files.readAllBytes(sourcePath);
        }
    }

    private static byte[] readBytesViaPython(Path sourcePath) throws IOException {
        Path script = Path.of(System.getProperty("user.dir")).resolve("scripts/read_binary.py");
        if (!Files.isRegularFile(script)) {
            throw new IOException("缺少 scripts/read_binary.py，无法读取加密 Excel");
        }
        IOException last = null;
        for (String python : new String[]{"python", "py", "python3"}) {
            try {
                return runPythonRead(python, script, sourcePath);
            } catch (IOException ex) {
                last = ex;
            }
        }
        throw last == null ? new IOException("未找到 python，无法读取加密 Excel") : last;
    }

    private static byte[] runPythonRead(String python, Path script, Path sourcePath) throws IOException {
        ProcessBuilder pb = new ProcessBuilder(
                python,
                script.toAbsolutePath().toString(),
                sourcePath.toAbsolutePath().toString());
        pb.redirectErrorStream(false);
        Process process = pb.start();
        byte[] data;
        String errText = "";
        try (InputStream out = process.getInputStream();
             InputStream err = process.getErrorStream()) {
            data = out.readAllBytes();
            errText = new String(err.readAllBytes(), StandardCharsets.UTF_8).trim();
            int code = process.waitFor();
            if (code != 0) {
                throw new IOException("python 读取 Excel 失败: " + errText);
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("python 读取被中断", ex);
        }
        if (data.length == 0) {
            throw new IOException("python 读取 Excel 为空" + (errText.isEmpty() ? "" : ": " + errText));
        }
        return data;
    }

    public static boolean hasZipMagic(byte[] data) {
        return data != null && data.length >= 4 && data[0] == 'P' && data[1] == 'K';
    }

    /** 只读文件头判断是否为 xlsx/xlsm zip，避免整文件进堆。 */
    public static boolean hasZipMagicOnDisk(Path sourcePath) throws IOException {
        try (InputStream in = new FileInputStream(sourcePath.toFile())) {
            byte[] head = new byte[4];
            int n = in.read(head);
            return n >= 2 && head[0] == 'P' && head[1] == 'K';
        }
    }

    /**
     * 优先从磁盘流式打开 Excel；仅 DLP 加密包装时才经 python 解出字节。
     */
    public static InputStream openExcelStream(Path sourcePath) throws IOException {
        if (hasZipMagicOnDisk(sourcePath)) {
            return new FileInputStream(sourcePath.toFile());
        }
        log.warn("磁盘文件不是 zip，改用 python 读取: {}", sourcePath);
        return new java.io.ByteArrayInputStream(loadExcelBytes(sourcePath));
    }

    private static String hexHead(byte[] data, int max) {
        if (data == null || data.length == 0) {
            return "";
        }
        int limit = Math.min(max, data.length);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < limit; i++) {
            if (i > 0) {
                sb.append(' ');
            }
            sb.append(String.format("%02x", data[i]));
        }
        return sb.toString();
    }
}
