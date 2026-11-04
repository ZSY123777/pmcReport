package com.pva.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;

/**
 * 季度报告 PPT 底板（明文 PK zip，扩展名 .bin 避免 Windows DLP 对 .pptx 透明加密）。
 *
 * <p>Java 直接读 .pptx 在 DLP 环境会得到密文；优先 data 缓存与 classpath {@code Y26-quarter-template.bin}。
 */
@Service
public class QuarterlyReportTemplateStore {

    private static final Logger log = LoggerFactory.getLogger(QuarterlyReportTemplateStore.class);

    private static final String CACHE_NAME = "quarterly-report-template.bin";
    private static final String CLASSPATH_BIN = "/quarterly/Y26-quarter-template.bin";

    @Value("${quarterly-report.template.directory:./data/quarterly-report-template}")
    private String directory;

    public Path cachePath() {
        return Paths.get(directory).toAbsolutePath().normalize().resolve(CACHE_NAME);
    }

    public InputStream openTemplate() throws IOException {
        Path plain = ensurePlainCache();
        return Files.newInputStream(plain);
    }

    private Path ensurePlainCache() throws IOException {
        Path cache = cachePath();
        if (isPlainZip(cache)) {
            return cache;
        }
        Path fromClasspath = materializeClasspathBin(cache);
        if (fromClasspath != null) {
            return fromClasspath;
        }
        if (runExtractScript(cache)) {
            if (isPlainZip(cache)) {
                return cache;
            }
        }
        throw new IOException(
                "季度报告 PPT 模板不可用（需明文 PK zip）。"
                        + "请将桌面模板写入 resources/quarterly/Y26-quarter-template.bin，"
                        + "或在服务器安装 Python 并保留 scripts/extract_quarterly_ppt_plain.py");
    }

    private Path materializeClasspathBin(Path cache) throws IOException {
        try (InputStream in = getClass().getResourceAsStream(CLASSPATH_BIN)) {
            if (in == null) {
                return null;
            }
            byte[] bytes = readAllBytes(in);
            if (!isPlainZip(bytes)) {
                log.warn("classpath {} 不是明文 PK zip，跳过", CLASSPATH_BIN);
                return null;
            }
            Files.createDirectories(cache.getParent());
            Path tmp = cache.resolveSibling(CACHE_NAME + ".tmp");
            Files.write(tmp, bytes);
            Files.move(tmp, cache, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            return cache;
        }
    }

    private boolean runExtractScript(Path cache) {
        Path script =
                Paths.get("scripts", "extract_quarterly_ppt_plain.py").toAbsolutePath().normalize();
        if (!Files.isRegularFile(script)) {
            return false;
        }
        try {
            ProcessBuilder pb =
                    new ProcessBuilder("python", script.toString(), cache.toString());
            pb.directory(Paths.get(".").toAbsolutePath().normalize().toFile());
            pb.redirectErrorStream(true);
            Process p = pb.start();
            long deadline = System.currentTimeMillis() + 120_000L;
            while (p.isAlive() && System.currentTimeMillis() < deadline) {
                Thread.sleep(200L);
            }
            if (p.isAlive()) {
                p.destroyForcibly();
                log.warn("extract_quarterly_ppt_plain.py 超时");
                return false;
            }
            if (p.exitValue() != 0) {
                log.warn("extract_quarterly_ppt_plain.py exit {}", p.exitValue());
                return false;
            }
            return true;
        } catch (Exception e) {
            log.warn("extract_quarterly_ppt_plain.py 失败: {}", e.getMessage());
            return false;
        }
    }

    private static boolean isPlainZip(Path path) {
        if (!Files.isRegularFile(path)) {
            return false;
        }
        try {
            byte[] head = Files.readAllBytes(path);
            return isPlainZip(head);
        } catch (IOException e) {
            return false;
        }
    }

    private static boolean isPlainZip(byte[] data) {
        return data != null && data.length >= 2 && data[0] == 'P' && data[1] == 'K';
    }

    private static byte[] readAllBytes(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) >= 0) {
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }
}
