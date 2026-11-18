package com.pva.service;

import com.pva.bottleneck.DemandSummaryExporter;
import com.pva.bottleneck.DemandSummaryImporter;
import com.pva.bottleneck.DemandSummaryImportTemplateBuilder;
import com.pva.excel.PvaExcelBytes;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class PvaDemandSummaryService {

    private final JdbcTemplate jdbcTemplate;

    public PvaDemandSummaryService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional
    public Map<String, Object> importExcel(String viewer, MultipartFile file) throws Exception {
        String user = requireUser(viewer);
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请选择 Excel 文件");
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        PvaExcelBytes.requireExcelFileName(name);
        File tmp = null;
        try {
            tmp = PvaExcelBytes.createImportTempFile(name);
            PvaExcelBytes.copyUploadToTemp(file, tmp);
            Path tmpPath = tmp.toPath();
            try (InputStream in = PvaExcelBytes.openExcelStream(tmpPath)) {
                return new DemandSummaryImporter(jdbcTemplate).importWorkbook(in, user);
            }
        } catch (IllegalArgumentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalArgumentException("读取 Excel 失败：" + ex.getMessage(), ex);
        } finally {
            if (tmp != null && tmp.exists() && !tmp.delete()) {
                tmp.deleteOnExit();
            }
        }
    }

    public byte[] exportExcel() throws Exception {
        return new DemandSummaryExporter(jdbcTemplate).export();
    }

    /** 写死表头 + 示例行的上传模板；导入逻辑不变。 */
    public byte[] importTemplate() throws Exception {
        return DemandSummaryImportTemplateBuilder.build();
    }

    public Map<String, Object> stats() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM dbo.BN_DemandSummary", Integer.class);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("table", "BN_DemandSummary");
        out.put("rowCount", count == null ? 0 : count);
        return out;
    }

    private static String requireUser(String viewer) {
        String user = viewer == null ? "" : viewer.trim();
        if (user.isEmpty()) {
            throw new IllegalArgumentException("请先登录");
        }
        return user;
    }
}
