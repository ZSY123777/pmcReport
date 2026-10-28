package com.pva.proddemand;

import com.pva.excel.PvaExcelBytes;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * 内置「2026投产需求计划」模版（表头/合并/公式区与 Git 一致）。
 * 字节来源见 {@link PpBundledTemplateResource}；首次解到 data/pp-bundled 明文缓存，导出只读此文件。
 */
@Component
public class PpBundledTemplate {

    private static final Logger log = LoggerFactory.getLogger(PpBundledTemplate.class);

    private static final Path CACHE_DIR = Path.of("data", "pp-bundled");
    private static final Path CACHED = CACHE_DIR.resolve("PP_ProdDemandPlan_template.xlsx");

    private volatile Path ready;

    public Path exportTemplatePath() throws IOException {
        return ensureCached().toAbsolutePath().normalize();
    }

    public Path openWritableCopy() throws IOException {
        Path tmp = Files.createTempFile("pp-bundled-", ".xlsx");
        Files.copy(ensureCached(), tmp, StandardCopyOption.REPLACE_EXISTING);
        tmp.toFile().deleteOnExit();
        return tmp.toAbsolutePath().normalize();
    }

    private Path ensureCached() throws IOException {
        Path local = ready;
        if (local != null && Files.isRegularFile(local) && PvaExcelBytes.hasZipMagicOnDisk(local)) {
            return local;
        }
        synchronized (this) {
            local = ready;
            if (local != null && Files.isRegularFile(local) && PvaExcelBytes.hasZipMagicOnDisk(local)) {
                return local;
            }
            if (Files.isRegularFile(CACHED)) {
                if (PvaExcelBytes.hasZipMagicOnDisk(CACHED)) {
                    ready = CACHED.toAbsolutePath().normalize();
                    return ready;
                }
                log.warn("delete invalid bundled template cache (not xlsx zip): {}", CACHED);
                Files.deleteIfExists(CACHED);
            }
            Files.createDirectories(CACHE_DIR);
            byte[] plain = PpBundledTemplateResource.loadPlainBytes();
            if (!PvaExcelBytes.hasZipMagic(plain)) {
                throw new IOException("内置投产模版不是有效 xlsx zip");
            }
            Files.write(CACHED, plain);
            ready = CACHED.toAbsolutePath().normalize();
            return ready;
        }
    }
}
