package com.pva.excel;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.net.URI;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;

/**
 * 读取 Excel 原始字节。企业 DLP 环境下 Java 直读可能是加密包装，退回 python 助手读取。
 * 与 {@link com.pva.service.PvaImportService} 上传逻辑共用。
 */
public final class PvaExcelBytes {

    private static final Logger log = LoggerFactory.getLogger(PvaExcelBytes.class);

    static {
        // xlsx 内单个 worksheet/sharedStrings 解压后常超过 POI 默认 100MB（与磁盘文件大小无关）
        org.apache.poi.util.IOUtils.setByteArrayMaxOverride(Integer.MAX_VALUE);
    }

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
        String suffix = ".xlsx";
        if (lower.endsWith(".xlsm")) {
            suffix = ".xlsm";
        } else if (lower.endsWith(".xls") && !lower.endsWith(".xlsm")) {
            suffix = ".xls";
        }
        Path dir = Path.of("target", "import-tmp");
        if (!dir.isAbsolute()) {
            dir = Path.of(System.getProperty("user.dir")).resolve(dir);
        }
        Files.createDirectories(dir);
        return Files.createTempFile(dir, "pva-import-", suffix).toFile();
    }

    /** 上传字节可能是 DLP 密文：只有确实不是有效 zip 时才走 python 解密。 */
    public static byte[] decryptViaPythonIfNeeded(byte[] bytes, String fileName) {
        if (bytes == null || bytes.length < 4 || hasZipMagic(bytes)) {
            // 头是 PK：再确认能当 zip 打开，避免 DLP 包装导致误判
            if (bytes != null && hasZipMagic(bytes) && isValidZip(bytes)) {
                return bytes;
            }
            if (bytes != null && hasZipMagic(bytes)) {
                log.warn("字节头是 PK 但不是有效 zip，按 DLP 密文处理");
            } else {
                return bytes;
            }
        }
        Path temp = null;
        try {
            temp = Files.createTempFile("pva-dlp-", fileName != null && fileName.toLowerCase().endsWith(".xlsm")
                    ? ".xlsm" : ".xlsx");
            Files.write(temp, bytes);
            byte[] plain = loadExcelBytes(temp);
            if (plain != null && hasZipMagic(plain)) {
                log.info("上传内容是 DLP 密文，已用 python 解密为明文 zip（{} 字节）", plain.length);
                return plain;
            }
        } catch (Exception e) {
            log.warn("DLP 解密失败（{}），按原字节处理", e.getMessage());
        } finally {
            if (temp != null) {
                try {
                    Files.deleteIfExists(temp);
                } catch (IOException ignored) {
                    // ignore
                }
            }
        }
        return bytes;
    }

    /** 用 zip 中央目录快速判断是否是完整 zip（不读内容）。 */
    private static boolean isValidZip(byte[] bytes) {
        try (java.util.zip.ZipInputStream zin =
                     new java.util.zip.ZipInputStream(new java.io.ByteArrayInputStream(bytes))) {
            java.util.zip.ZipEntry first = zin.getNextEntry();
            return first != null;
        } catch (Exception e) {
            return false;
        }
    }

    public static byte[] loadExcelBytes(Path sourcePath) throws IOException {
        if (hasZipMagicOnDisk(sourcePath)) {
            byte[] fromDisk = readAllBytesReliable(sourcePath);
            if (hasZipMagic(fromDisk)) {
                return fromDisk;
            }
            log.warn("文件头为 PK 但整文件读入非 zip，改用 NIO 重读: {}", sourcePath);
            fromDisk = Files.readAllBytes(sourcePath);
            if (hasZipMagic(fromDisk)) {
                return fromDisk;
            }
        }
        byte[] data = readAllBytesReliable(sourcePath);
        if (!isWindows()) {
            // Linux 上 python 读到的字节与 Java 相同，不能解开 Windows DLP。
            // 网页上传能成功，是因为浏览器在 Windows 上打开文件时已经被解密，传到服务器的是明文 zip。
            throw new IOException(buildInvalidZipMessage(sourcePath, data));
        }
        if (!hasZipMagic(data)) {
            log.warn("Java 直读不是 zip，改用 python read_binary: {}", sourcePath);
            data = readBytesViaPython(sourcePath);
        }
        if (!hasZipMagic(data)) {
            log.warn("read_binary 仍非 zip，尝试 openpyxl 重写: {}", sourcePath);
            data = repairExcelBytesViaOpenpyxl(sourcePath);
        }
        if (!hasZipMagic(data)) {
            log.error("invalid excel zip magic path={} size={} head={}",
                    sourcePath, data.length, hexHead(data, 8));
            throw new IOException(buildInvalidZipMessage(sourcePath, data));
        }
        return data;
    }

    private static String buildInvalidZipMessage(Path sourcePath, byte[] data) {
        String os = System.getProperty("os.name", "");
        String head = hexHead(data, 8);
        long size = Files.exists(sourcePath) ? safeSize(sourcePath) : -1;
        StringBuilder msg = new StringBuilder("Excel 不是有效的 xlsx/xlsm zip 包");
        if (size >= 0) {
            msg.append("（大小 ").append(size).append(" 字节，文件头 ").append(head).append("）");
        }
        if (!os.toLowerCase().contains("win")) {
            String pathText = sourcePath == null ? "" : sourcePath.toString().replace('\\', '/');
            String name = sourcePath == null ? "" : String.valueOf(sourcePath.getFileName());
            boolean ppTpl = name.contains("PP_ProdDemandPlan_template")
                    || name.startsWith("pp-template-src-")
                    || pathText.contains("/pp-bundled/");
            boolean uploadTmp = name.startsWith("pva-import-")
                    || pathText.contains("/import-tmp/")
                    || pathText.contains("/tmp/")
                    || pathText.contains("/target/import-tmp/");
            if (ppTpl) {
                msg.append("。投产导出内置模版在 Linux 上是 DLP 密文（Windows 打包/拷贝时常被透明加密）。")
                        .append("请在 Windows 运行 pva-service/scripts/publish-pp-template-to-remote.ps1 ")
                        .append("把明文模版同步到服务器 data/pp-bundled/ 后再导出");
            } else if (uploadTmp) {
                // 浏览器上传到 Linux：字节已是密文（飞书内置浏览器 / 未解密的共享盘拷贝）
                msg.append("。这是网页上传内容，但浏览器送来的仍是公司 DLP 密文，Linux 无法解密。")
                        .append("请勿用飞书内置浏览器上传；改用 Chrome / Edge 打开本页，")
                        .append("或先用本机 Excel 打开该文件另存为新 xlsx 后再上传");
            } else {
                msg.append("。自动抓取读到的是挂载盘上的 DLP 密文，Linux 无法解密。")
                        .append("请配置 PVA_BOM_DECRYPT_URL（Windows 解密助手），")
                        .append("或运行 部署脚本/scripts/publish-rd-bom-for-autofetch.ps1 同步明文到 autofetch-inbox 后再抓取");
            }
        }
        return msg.toString();
    }

    private static long safeSize(Path path) {
        try {
            return Files.size(path);
        } catch (IOException ex) {
            return -1;
        }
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
        Path script = resolveReadBinaryScript();
        IOException last = null;
        for (String python : pythonCommands()) {
            try {
                return runPythonRead(python, script, sourcePath);
            } catch (IOException ex) {
                last = ex;
            }
        }
        throw last == null ? new IOException("未找到 python3/python，无法读取加密 Excel") : last;
    }

    /**
     * 解析 read_binary.py：部署目录 scripts、jar 旁、开发目录 pva-service/scripts，或从 jar 内资源解压。
     */
    public static Path resolveReadBinaryScript() throws IOException {
        List<Path> candidates = new ArrayList<Path>();
        String envDir = System.getenv("PVA_SCRIPTS_DIR");
        if (envDir != null && !envDir.trim().isEmpty()) {
            candidates.add(Paths.get(envDir.trim()).resolve("read_binary.py"));
        }
        candidates.add(Paths.get(System.getProperty("user.dir")).resolve("scripts/read_binary.py"));
        Path jarDir = codeSourceDirectory();
        if (jarDir != null) {
            candidates.add(jarDir.resolve("scripts/read_binary.py"));
            Path parent = jarDir.getParent();
            if (parent != null) {
                candidates.add(parent.resolve("scripts/read_binary.py"));
            }
        }
        candidates.add(Paths.get("scripts/read_binary.py").toAbsolutePath());
        candidates.add(Paths.get("pva-service/scripts/read_binary.py").toAbsolutePath());
        for (Path candidate : candidates) {
            if (candidate != null && Files.isRegularFile(candidate)) {
                return candidate.toAbsolutePath().normalize();
            }
        }
        return materializeBundledScript("read_binary.py");
    }

    private static Path codeSourceDirectory() {
        try {
            URL location = PvaExcelBytes.class.getProtectionDomain().getCodeSource().getLocation();
            if (location == null) {
                return null;
            }
            URI uri = location.toURI();
            Path path = Paths.get(uri);
            if (Files.isDirectory(path)) {
                return path.toAbsolutePath().normalize();
            }
            Path parent = path.getParent();
            return parent == null ? null : parent.toAbsolutePath().normalize();
        } catch (Exception ex) {
            return null;
        }
    }

    /** openpyxl 重写 xlsx（中央目录异常等）；也用于 EVB BOM 导入。 */
    public static File repairXlsxViaOpenpyxlFile(Path sourcePath) throws IOException {
        Path script = resolveBundledScript("repair_xlsx_openpyxl.py");
        File out = File.createTempFile("pva-xlsx-repair-", ".xlsx");
        IOException last = null;
        for (String[] cmd : pythonCommandPrefixes()) {
            try {
                ProcessBuilder pb = new ProcessBuilder();
                pb.command().addAll(java.util.Arrays.asList(cmd));
                pb.command().add("-u");
                pb.command().add(script.toAbsolutePath().toString());
                pb.command().add(sourcePath.toAbsolutePath().toString());
                pb.command().add(out.getAbsolutePath());
                pb.redirectErrorStream(true);
                Process proc = pb.start();
                String err = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim();
                int code = proc.waitFor();
                if (code == 0 && out.isFile() && out.length() > 100 && hasZipMagicOnDisk(out.toPath())) {
                    return out;
                }
                last = new IOException("openpyxl repair exit " + code
                        + " outLen=" + (out.isFile() ? out.length() : -1)
                        + (err.isEmpty() ? "" : ": " + err));
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                last = new IOException("openpyxl repair interrupted", ex);
            } catch (IOException ex) {
                last = ex;
            }
        }
        if (out.exists() && !out.delete()) {
            out.deleteOnExit();
        }
        throw last == null ? new IOException("未找到 python3/python，无法 openpyxl 修复") : last;
    }

    private static byte[] repairExcelBytesViaOpenpyxl(Path sourcePath) throws IOException {
        File repaired = repairXlsxViaOpenpyxlFile(sourcePath);
        try {
            return Files.readAllBytes(repaired.toPath());
        } finally {
            if (!repaired.delete()) {
                repaired.deleteOnExit();
            }
        }
    }

    public static Path resolveBundledScript(String scriptName) throws IOException {
        List<Path> candidates = new ArrayList<Path>();
        String envDir = System.getenv("PVA_SCRIPTS_DIR");
        if (envDir != null && !envDir.trim().isEmpty()) {
            candidates.add(Paths.get(envDir.trim()).resolve(scriptName));
        }
        candidates.add(Paths.get(System.getProperty("user.dir")).resolve("scripts").resolve(scriptName));
        Path jarDir = codeSourceDirectory();
        if (jarDir != null) {
            candidates.add(jarDir.resolve("scripts").resolve(scriptName));
            Path parent = jarDir.getParent();
            if (parent != null) {
                candidates.add(parent.resolve("scripts").resolve(scriptName));
            }
        }
        candidates.add(Paths.get("pva-service/scripts").resolve(scriptName).toAbsolutePath());
        for (Path candidate : candidates) {
            if (Files.isRegularFile(candidate)) {
                return candidate.toAbsolutePath().normalize();
            }
        }
        return materializeBundledScript(scriptName);
    }

    private static Path materializeBundledScript(String scriptName) throws IOException {
        String resource = "scripts/" + scriptName;
        try (InputStream in = PvaExcelBytes.class.getClassLoader().getResourceAsStream(resource)) {
            if (in == null) {
                throw new IOException("缺少 scripts/" + scriptName);
            }
            Path dir = Paths.get(System.getProperty("java.io.tmpdir"), "pva-scripts");
            Files.createDirectories(dir);
            Path script = dir.resolve(scriptName);
            Files.copy(in, script, StandardCopyOption.REPLACE_EXISTING);
            return script.toAbsolutePath().normalize();
        }
    }

    private static byte[] runPythonRead(String python, Path script, Path sourcePath) throws IOException {
        ProcessBuilder pb = new ProcessBuilder(
                python,
                "-u",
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

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("win");
    }

    /** Windows 用 python/py（DLP 透明解密）；Linux 只有 python3/python，且不能解密 DLP。 */
    private static String[][] pythonCommandPrefixes() {
        if (isWindows()) {
            return new String[][] {{"py", "-3"}, {"python3"}, {"python"}};
        }
        return new String[][] {{"python3"}, {"python"}};
    }

    private static String[] pythonCommands() {
        String[][] prefixes = pythonCommandPrefixes();
        String[] out = new String[prefixes.length];
        for (int i = 0; i < prefixes.length; i++) {
            out[i] = String.join(" ", prefixes[i]);
        }
        return out;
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
     * 是否为「真 Excel」：xlsx/xlsm 的 zip（PK）或老 .xls 的 OLE2（D0 CF 11 E0）。
     * SAP 导出的 GBK TSV（扩展名 .xls 的纯文本）两者都不满足。
     */
    public static boolean hasOfficeMagicOnDisk(Path sourcePath) throws IOException {
        try (InputStream in = new FileInputStream(sourcePath.toFile())) {
            byte[] head = new byte[8];
            int n = in.read(head);
            if (n >= 2 && head[0] == 'P' && head[1] == 'K') {
                return true;
            }
            return n >= 4 && head[0] == (byte) 0xD0 && head[1] == (byte) 0xCF
                    && head[2] == (byte) 0x11 && head[3] == (byte) 0xE0;
        }
    }

    /** 可靠读全量字节（FileInputStream 失败回退 NIO）。供 SAP TSV 等非 Excel 文件用。 */
    public static byte[] readAllBytesFromDisk(Path sourcePath) throws IOException {
        return readAllBytesReliable(sourcePath);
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

    /**
     * 上传/缓存的模版若是 DLP 包装，解成标准 xlsx 再落盘，避免每次导出重复走 python。
     */
    public static void ensurePlainXlsxOnDisk(Path path) throws IOException {
        if (path == null || !Files.isRegularFile(path)) {
            return;
        }
        if (hasZipMagicOnDisk(path)) {
            return;
        }
        log.info("模版落盘标准化 xlsx: {}", path);
        byte[] plain = loadExcelBytes(path);
        if (!hasZipMagic(plain)) {
            throw new IOException("无法将模版解为标准 xlsx: " + path);
        }
        Files.write(path, plain);
        if (!hasZipMagicOnDisk(path)) {
            throw new IOException("模版标准化后仍非 zip: " + path);
        }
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
