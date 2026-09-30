package com.pva.proddemand;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** 内置「2026投产需求计划」模版（表头样式/框线/合并单元格）。 */
@Component
public class PpBundledTemplate {

    static final String RESOURCE = "excel/PP_ProdDemandPlan_template.xlsx";
    private static final Path CACHE_DIR = Path.of("data", "pp-bundled");
    private static final Path CACHED = CACHE_DIR.resolve("PP_ProdDemandPlan_template.xlsx");

    private volatile Path ready;

    public Path openWritableCopy() throws IOException {
        Path base = ensureCached();
        Files.createDirectories(CACHE_DIR);
        Path copy = Files.createTempFile(CACHE_DIR, "pp-export-", ".xlsx");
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
            ClassPathResource resource = new ClassPathResource(RESOURCE);
            if (!resource.exists()) {
                throw new IllegalStateException("缺少内置模版 " + RESOURCE + "（请放入 resources/excel）");
            }
            Files.createDirectories(CACHE_DIR);
            try (InputStream in = resource.getInputStream()) {
                Files.copy(in, CACHED, StandardCopyOption.REPLACE_EXISTING);
            }
            ready = CACHED.toAbsolutePath().normalize();
            return ready;
        }
    }
}
