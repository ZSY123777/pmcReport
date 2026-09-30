package com.pva.proddemand;

import org.springframework.stereotype.Component;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** 按版本保留用户上传的 Excel，导出时优先用同一份（样式与列布局一致）。 */
@Component
public class PpUploadTemplateStore {

    private static final Path ROOT = Path.of("data", "pp-upload");

    public void save(File uploaded, String uploadUser, String versionNo) throws IOException {
        if (uploaded == null || !uploaded.isFile()) {
            return;
        }
        Path dir = ROOT.resolve(safe(uploadUser));
        Files.createDirectories(dir);
        Files.copy(uploaded.toPath(), dir.resolve(safe(versionNo) + ".xlsx"), StandardCopyOption.REPLACE_EXISTING);
    }

    public boolean hasUpload(String uploadUser, String versionNo) {
        return Files.isRegularFile(uploadPath(uploadUser, versionNo));
    }

    public Path openWritableCopy(String uploadUser, String versionNo, PpBundledTemplate bundled) throws IOException {
        Path upload = uploadPath(uploadUser, versionNo);
        if (Files.isRegularFile(upload)) {
            Path copy = Files.createTempFile(ROOT, "pp-export-", ".xlsx");
            Files.copy(upload, copy, StandardCopyOption.REPLACE_EXISTING);
            return copy;
        }
        return bundled.openWritableCopy();
    }

    private static Path uploadPath(String uploadUser, String versionNo) {
        return ROOT.resolve(safe(uploadUser)).resolve(safe(versionNo) + ".xlsx");
    }

    private static String safe(String s) {
        if (s == null || s.isEmpty()) {
            return "_";
        }
        return s.replaceAll("[\\\\/:*?\"<>|]", "_");
    }
}
