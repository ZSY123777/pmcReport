package com.pva.proddemand;

import com.pva.excel.PvaExcelBytes;
import org.springframework.jdbc.core.JdbcTemplate;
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
        Path dest = dir.resolve(safe(versionNo) + ".xlsx");
        Files.copy(uploaded.toPath(), dest, StandardCopyOption.REPLACE_EXISTING);
        PvaExcelBytes.ensurePlainXlsxOnDisk(dest);
    }

    public boolean hasUpload(String uploadUser, String versionNo) {
        return Files.isRegularFile(uploadPath(uploadUser, versionNo));
    }

    public void trimStoredTemplate(String uploadUser, String versionNo, JdbcTemplate jdbc) throws IOException {
        Path upload = uploadPath(uploadUser, versionNo);
        if (!Files.isRegularFile(upload)) {
            return;
        }
        PpExportTemplateTrim.trimStoredTemplate(upload, jdbc, uploadUser, versionNo);
    }

    /** 导出只读模版路径（内存回填，不复制整文件）。 */
    public Path exportTemplatePath(String uploadUser, String versionNo, PpBundledTemplate bundled) throws IOException {
        Path upload = uploadPath(uploadUser, versionNo);
        if (Files.isRegularFile(upload)) {
            PvaExcelBytes.ensurePlainXlsxOnDisk(upload);
            return upload.toAbsolutePath().normalize();
        }
        return bundled.exportTemplatePath();
    }

    /** @deprecated 仅兼容旧调用；导出请用 {@link #exportTemplatePath} */
    public Path openWritableCopy(String uploadUser, String versionNo, PpBundledTemplate bundled) throws IOException {
        return exportTemplatePath(uploadUser, versionNo, bundled);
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
