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
            Path existing = findExistingPlainTemplate();
            if (existing != null) {
                ready = existing.toAbsolutePath().normalize();
                return ready;
            }
            if (Files.isRegularFile(CACHED)) {
                log.warn("delete invalid bundled template cache (not xlsx zip): {}", CACHED);
                Files.deleteIfExists(CACHED);
            }
            Files.createDirectories(CACHE_DIR);
            byte[] plain = PpBundledTemplateResource.loadPlainBytes();
            if (!PvaExcelBytes.hasZipMagic(plain)) {
                throw new IOException("内置投产模版不是有效 xlsx zip");
            }
            Files.write(CACHED, plain);
            if (!PvaExcelBytes.hasZipMagicOnDisk(CACHED)) {
                throw new IOException("写出 data/pp-bundled 后仍非 xlsx zip（请运行 publish-pp-template-to-remote.ps1）");
            }
            ready = CACHED.toAbsolutePath().normalize();
            return ready;
        }
    }

    /** Prefer on-disk plaintext cache (Windows publish) before classpath (may be DLP ciphertext on Linux). */
    private static Path findExistingPlainTemplate() throws IOException {
        for (Path candidate : plainTemplateCandidates()) {
            if (Files.isRegularFile(candidate) && PvaExcelBytes.hasZipMagicOnDisk(candidate)) {
                log.info("PP export template from {}", candidate.toAbsolutePath().normalize());
                return candidate;
            }
        }
        return null;
    }

    private static java.util.List<Path> plainTemplateCandidates() {
        java.util.List<Path> out = new java.util.ArrayList<Path>();
        String env = System.getenv("PVA_PP_TEMPLATE_PLAIN");
        if (env != null && !env.trim().isEmpty()) {
            out.add(Path.of(env.trim()));
        }
        out.add(CACHED);
        String deploy = System.getenv("DEPLOY_DIR");
        if (deploy != null && !deploy.trim().isEmpty()) {
            out.add(Path.of(deploy.trim(), "data", "pp-bundled", "PP_ProdDemandPlan_template.xlsx"));
        }
        out.add(Path.of("/home/l/local/budget/data/pp-bundled/PP_ProdDemandPlan_template.xlsx"));
        return out;
    }
}
