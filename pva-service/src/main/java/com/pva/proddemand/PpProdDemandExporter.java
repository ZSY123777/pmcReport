package com.pva.proddemand;

import com.pva.service.PpProdDemandXlsmExporter;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.file.Path;

/** 导出：在上传/内置模版上内存回填，保留表头样式。 */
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
        templateStore.trimStoredTemplate(uploadUser, versionNo, jdbcTemplate);
        Path template = templateStore.exportTemplatePath(uploadUser, versionNo, bundledTemplate);
        return new PpTemplateExporter(jdbcTemplate).fill(template, uploadUser, versionNo, projectType);
    }

    public byte[] exportPcDetail(String uploadUser, String versionNo, String restrictPc, String exportStamp,
                                 String viewerMc, PpProdDemandXlsmExporter xlsmExporter) throws Exception {
        templateStore.trimStoredTemplate(uploadUser, versionNo, jdbcTemplate);
        Path template = templateStore.exportTemplatePath(uploadUser, versionNo, bundledTemplate);
        String apiBase = xlsmExporter == null ? "" : xlsmExporter.apiBaseForExport();
        PpTemplateExporter.PcExportWorkbook filled = new PpTemplateExporter(jdbcTemplate).fillPcDetailWorkbook(
                template, uploadUser, versionNo, restrictPc, exportStamp, apiBase, viewerMc);
        if (xlsmExporter != null) {
            return xlsmExporter.wrapSubmitWorkbookOrPlain(filled.bytes, 7, filled.detailSheetName);
        }
        return filled.bytes;
    }
}
