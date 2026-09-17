package com.pva.bottleneck;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * 内置标准瓶颈导出模板（classpath:bottleneck/bn-export-template.xlsx）。
 * 启动时解压到本地缓存，导出时复制一份再填数，避免多人并发写同一文件。
 */
@Component
public class BnBundledTemplate {

    static final String RESOURCE_XLSX = "bottleneck/bn-export-template.xlsx";

    private static final Path CACHE_DIR = Path.of("data", "bn-bundled");
    private static final Path CACHED_TEMPLATE = CACHE_DIR.resolve("bn-export-template.xlsx");

    private volatile Path ready;

    /** 返回可读的模板副本路径（每次导出复制，线程安全）。 */
    public Path openWritableCopy() throws IOException {
        Path base = ensureCached();
        Path copy = Files.createTempFile(CACHE_DIR, "bn-export-", ".xlsx");
        Files.copy(base, copy, StandardCopyOption.REPLACE_EXISTING);
        return copy;
    }

    private Path ensureCached() throws IOException {
        Path local = ready;
        if (local != null && Files.isRegularFile(local)) {
            return local;
        }
        synchronized (this) {
            local = ready;
            if (local != null && Files.isRegularFile(local)) {
                return local;
            }
            ClassPathResource resource = new ClassPathResource(RESOURCE_XLSX);
            if (!resource.exists()) {
                throw new IllegalStateException(
                        "缺少内置瓶颈导出模板 " + RESOURCE_XLSX
                                + "，请运行 pva-service/scripts/build-bn-export-template.py 生成");
            }
            Files.createDirectories(CACHE_DIR);
            try (InputStream in = resource.getInputStream()) {
                Files.copy(in, CACHED_TEMPLATE, StandardCopyOption.REPLACE_EXISTING);
            }
            ready = CACHED_TEMPLATE.toAbsolutePath().normalize();
            return ready;
        }
    }
}
