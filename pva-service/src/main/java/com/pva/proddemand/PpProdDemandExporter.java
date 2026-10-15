package com.pva.proddemand;

import com.pva.service.PpProdDemandXlsmExporter;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.file.Files;
import java.nio.file.Path;

/** 导出：复制上传模版（或内置模版）后回填，保留表头样式。 */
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
        Path copy = templateStore.openWritableCopy(uploadUser, versionNo, bundledTemplate);
        try {
            return new PpTemplateExporter(jdbcTemplate).fill(copy, uploadUser, versionNo, projectType);
        } finally {
            Files.deleteIfExists(copy);
        }
    }

    public byte[] exportPcDetail(String uploadUser, String versionNo, String restrictPc, String exportStamp,
                                 String viewerMc, PpProdDemandXlsmExporter xlsmExporter) throws Exception {
        Path copy = templateStore.openWritableCopy(uploadUser, versionNo, bundledTemplate);
        try {
            String apiBase = xlsmExporter == null ? "" : xlsmExporter.apiBaseForExport();
            PpTemplateExporter.PcExportWorkbook filled = new PpTemplateExporter(jdbcTemplate).fillPcDetailWorkbook(
                    copy, uploadUser, versionNo, restrictPc, exportStamp, apiBase, viewerMc);
            if (xlsmExporter != null) {
                return xlsmExporter.wrapSubmitWorkbookOrPlain(filled.bytes, 7, filled.detailSheetName);
            }
            return filled.bytes;
        } finally {
            Files.deleteIfExists(copy);
        }
    }
}
