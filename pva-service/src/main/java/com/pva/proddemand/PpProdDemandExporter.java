package com.pva.proddemand;

import com.pva.service.PpProdDemandXlsmExporter;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.file.Path;

/** 导出：只用内置系统模版回填，并去掉模版里的行分组和已隐藏行。 */
public class PpProdDemandExporter {

    private final JdbcTemplate jdbcTemplate;
    private final PpUploadTemplateStore templateStore;
    private final PpBundledTemplate bundledTemplate;

    public PpProdDemandExporter(JdbcTemplate jdbcTemplate, PpUploadTemplateStore templateStore,
                                PpBundledTemplate bundledTemplate) {
        this.jdbcTemplate = jdbcTemplate;
        this.templateStore = templateStore;
        this.bundledTemplate = bundledTemplate;
    }

    public byte[] export(String uploadUser, String versionNo) throws Exception {
        return export(uploadUser, versionNo, null);
    }

    public byte[] export(String uploadUser, String versionNo, String projectType) throws Exception {
        return export(uploadUser, versionNo, projectType, null);
    }

    public byte[] export(String uploadUser, String versionNo, String projectType, String compareVersionNo)
            throws Exception {
        Path template = templateStore.exportTemplatePath(uploadUser, versionNo, bundledTemplate);
        return new PpTemplateExporter(jdbcTemplate).fill(template, uploadUser, versionNo, projectType, compareVersionNo);
    }

    public byte[] exportPcDetail(String uploadUser, String versionNo, String restrictPc, String exportStamp,
                                 String viewerMc, PpProdDemandXlsmExporter xlsmExporter,
                                 boolean includeSubmit, java.time.LocalDate openFrom) throws Exception {
        Path template = templateStore.exportTemplatePath(uploadUser, versionNo, bundledTemplate);
        String apiBase = includeSubmit && xlsmExporter != null ? xlsmExporter.apiBaseForExport() : "";
        PpTemplateExporter.PcExportWorkbook filled = new PpTemplateExporter(jdbcTemplate).fillPcDetailWorkbook(
                template, uploadUser, versionNo, restrictPc, exportStamp, apiBase, viewerMc, openFrom);
        if (includeSubmit && xlsmExporter != null) {
            return xlsmExporter.wrapSubmitWorkbookOrPlain(filled.bytes, 7, filled.detailSheetName);
        }
        return filled.bytes;
    }
}
