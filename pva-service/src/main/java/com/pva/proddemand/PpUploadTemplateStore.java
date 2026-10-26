package com.pva.proddemand;

import com.pva.excel.PvaExcelBytes;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * 按版本保留用户上传 Excel，仅供导入留档。
 * 汇总导出只用内置系统模版，不沿用上传文件里的筛选和折叠。
 */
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

    /** 导出只用内置系统模版。 */
    public Path exportTemplatePath(String uploadUser, String versionNo, PpBundledTemplate bundled) throws IOException {
        return bundled.exportTemplatePath();
    }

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
