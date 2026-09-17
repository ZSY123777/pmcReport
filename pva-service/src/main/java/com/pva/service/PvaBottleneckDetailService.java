package com.pva.service;

import com.pva.bottleneck.BnSheetNames;
import com.pva.bottleneck.BottleneckDetailImporter;
import com.pva.bottleneck.BottleneckStyledExporter;
import com.pva.excel.PvaExcelBytes;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StreamUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class PvaBottleneckDetailService {

    private final JdbcTemplate jdbcTemplate;
    private final PvaViewAllService viewAllService;

    public PvaBottleneckDetailService(JdbcTemplate jdbcTemplate, PvaViewAllService viewAllService) {
        this.jdbcTemplate = jdbcTemplate;
        this.viewAllService = viewAllService;
    }

    public synchronized void ensureTables() {
        try {
            ClassPathResource resource = new ClassPathResource("sql/BottleneckDetail.sql");
            if (!resource.exists()) {
                return;
            }
            String sql = stripBom(StreamUtils.copyToString(resource.getInputStream(), StandardCharsets.UTF_8));
            for (String batch : sql.split("(?m)^GO\\s*$")) {
                String stmt = batch.trim();
                if (!stmt.isEmpty()) {
                    jdbcTemplate.execute(stmt);
                }
            }
        } catch (Exception ex) {
            throw new IllegalStateException("初始化瓶颈明细表失败: " + ex.getMessage(), ex);
        }
    }

    @Transactional
    public Map<String, Object> importExcel(String viewer, MultipartFile file) throws Exception {
        ensureTables();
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
                return new BottleneckDetailImporter(jdbcTemplate).importWorkbook(in, user);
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

    public byte[] exportExcel(String viewer) throws Exception {
        ensureTables();
        String user = requireUser(viewer);
        return new BottleneckStyledExporter(jdbcTemplate).export(user);
    }

    public List<Map<String, Object>> stats(String viewer) {
        ensureTables();
        String user = requireUser(viewer);
        boolean viewAll = viewAllService.isViewAll(user);
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (String sheet : BnSheetNames.rawSheets()) {
            String table = BnSheetNames.tableForSheet(sheet);
            String sql = "SELECT COUNT(1) FROM dbo." + table
                    + (viewAll ? "" : " WHERE UploadUser = ?");
            Integer count = viewAll
                    ? jdbcTemplate.queryForObject(sql, Integer.class)
                    : jdbcTemplate.queryForObject(sql, Integer.class, user);
            Map<String, Object> item = new LinkedHashMap<String, Object>();
            item.put("sheet", sheet);
            item.put("table", table);
            item.put("rowCount", count == null ? 0 : count);
            out.add(item);
        }
        return out;
    }

    public Map<String, Object> scope(String viewer) {
        String user = requireUser(viewer);
        Map<String, Object> out = viewAllService.scope(user);
        out.put("canUpload", Boolean.TRUE);
        return out;
    }

    private static String stripBom(String text) {
        if (text != null && !text.isEmpty() && text.charAt(0) == '\uFEFF') {
            return text.substring(1);
        }
        return text;
    }

    private static String requireUser(String viewer) {
        String user = viewer == null ? "" : viewer.trim();
        if (user.isEmpty()) {
            throw new IllegalArgumentException("请先登录");
        }
        return user;
    }
}
