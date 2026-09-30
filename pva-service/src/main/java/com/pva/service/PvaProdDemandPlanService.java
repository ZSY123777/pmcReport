package com.pva.service;

import com.pva.PvaUploadAccess;
import com.pva.excel.PvaExcelBytes;
import com.pva.proddemand.PpBundledTemplate;
import com.pva.proddemand.PpProdDemandExporter;
import com.pva.proddemand.PpProdDemandImporter;
import com.pva.proddemand.PpProdDetailDiff;
import com.pva.proddemand.PpUploadTemplateStore;
import com.pva.proddemand.PpUploadVersion;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class PvaProdDemandPlanService {

    private final JdbcTemplate jdbcTemplate;
    private final PvaViewAllService viewAllService;
    private final PpUploadTemplateStore templateStore;
    private final PpBundledTemplate bundledTemplate;

    public PvaProdDemandPlanService(JdbcTemplate jdbcTemplate, PvaViewAllService viewAllService,
                                    PpUploadTemplateStore templateStore, PpBundledTemplate bundledTemplate) {
        this.jdbcTemplate = jdbcTemplate;
        this.viewAllService = viewAllService;
        this.templateStore = templateStore;
        this.bundledTemplate = bundledTemplate;
    }

    public Map<String, Object> importExcel(String viewer, MultipartFile file) throws Exception {
        String user = requireUser(viewer);
        PvaUploadAccess.require(viewer);
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请选择 Excel 文件");
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        PvaExcelBytes.requireExcelFileName(name);
        File tmp = null;
        try {
            tmp = PvaExcelBytes.createImportTempFile(name);
            PvaExcelBytes.copyUploadToTemp(file, tmp);
            Map<String, Object> result;
            try (InputStream in = PvaExcelBytes.openExcelStream(tmp.toPath())) {
                result = new PpProdDemandImporter(jdbcTemplate).importWorkbook(in, user);
            }
            String versionNo = String.valueOf(result.get("versionNo"));
            templateStore.save(tmp, user, versionNo);
            return result;
        } finally {
            if (tmp != null && tmp.exists() && !tmp.delete()) {
                tmp.deleteOnExit();
            }
        }
    }

    public byte[] exportExcel(String viewer, String versionNo, String projectType) throws Exception {
        String user = requireUser(viewer);
        String ver = resolveVersion(user, versionNo);
        return new PpProdDemandExporter(jdbcTemplate, templateStore, bundledTemplate).export(user, ver, projectType);
    }

    /** 投产明细差异对比：current vs compare，按 (项目+Item+周) 匹配算差值。 */
    public Map<String, Object> diff(String viewer, String versionNo, String compareVersionNo) {
        String user = requireUser(viewer);
        String cur = resolveVersion(user, versionNo);
        String prev = compareVersionNo;
        // 不传对比版本时，同版本内对比最新两批（cur == prev）
        if (prev == null || prev.trim().isEmpty()) {
            prev = cur;
        }
        return new PpProdDetailDiff(jdbcTemplate).compute(user, cur, prev);
    }

    private String autoPrevVersion(String user, String currentVersion) {
        List<String> versions = new ArrayList<>();
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT DISTINCT VersionNo FROM dbo.PP_ProdDetail WHERE UploadUser=? ORDER BY VersionNo DESC",
                    user);
            for (Map<String, Object> r : rows) {
                versions.add(String.valueOf(r.get("VersionNo")));
            }
        } catch (Exception ignored) {
            // table may not exist
        }
        // 同月内取前一周，跨月取上月最后一版
        String month = currentVersion.substring(0, 6);
        String prevSameMonth = null;
        String prevOther = null;
        for (String v : versions) {
            if (v.equals(currentVersion)) continue;
            if (v.startsWith(month)) {
                if (prevSameMonth == null || v.compareTo(prevSameMonth) > 0) {
                    if (v.compareTo(currentVersion) < 0) {
                        prevSameMonth = v;
                    }
                }
            } else if (v.compareTo(currentVersion) < 0) {
                if (prevOther == null || v.compareTo(prevOther) > 0) {
                    prevOther = v;
                }
            }
        }
        return prevSameMonth != null ? prevSameMonth : prevOther;
    }

    public Map<String, Object> meta(String viewer) {
        String user = requireUser(viewer);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("currentVersion", PpUploadVersion.now());
        out.put("versions", listVersions(user));
        out.put("projectTypes", listProjectTypes(user));
        out.put("viewAll", Boolean.valueOf(viewAllService.canEditMcData(viewer)));
        return out;
    }

    public Map<String, Object> preview(String viewer, String versionNo) {
        String user = requireUser(viewer);
        String ver = resolveVersion(user, versionNo);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("versionNo", ver);
        out.put("projectTypes", listProjectTypesWithCount(user, ver));
        out.put("yieldRows", countDistinct("PP_Yield", user, ver));
        out.put("detailRows", countDistinct("PP_ProdDetail", user, ver));
        out.put("uploadTime", latestUploadTime(user, ver));
        return out;
    }

    private List<String> listProjectTypes(String user) {
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT DISTINCT ProjectType FROM dbo.PP_BetaRamp WHERE UploadUser=? ORDER BY ProjectType", user);
            List<String> out = new ArrayList<>();
            for (Map<String, Object> r : rows) {
                Object v = r.get("ProjectType");
                if (v != null && !String.valueOf(v).isEmpty()) {
                    out.add(String.valueOf(v));
                }
            }
            return out;
        } catch (Exception ignored) {
            return new ArrayList<>();
        }
    }

    private List<Map<String, Object>> listProjectTypesWithCount(String user, String versionNo) {
        try {
            return jdbcTemplate.queryForList(
                    "SELECT ProjectType, COUNT(DISTINCT RowNo) AS Rows, COUNT(1) AS Cells "
                            + "FROM dbo.PP_BetaRamp WHERE UploadUser=? AND VersionNo=? "
                            + "GROUP BY ProjectType ORDER BY ProjectType",
                    user, versionNo);
        } catch (Exception ignored) {
            return new ArrayList<>();
        }
    }

    private List<Map<String, Object>> listVersions(String user) {
        List<Map<String, Object>> list = new ArrayList<>();
        try {
            list = jdbcTemplate.queryForList(
                    "SELECT VersionNo, MAX(UploadTime) AS UploadTime, "
                            + "SUM(CASE WHEN src='beta' THEN cnt ELSE 0 END) AS betaCells, "
                            + "SUM(CASE WHEN src='yield' THEN cnt ELSE 0 END) AS yieldCells, "
                            + "SUM(CASE WHEN src='detail' THEN cnt ELSE 0 END) AS detailCells "
                            + "FROM ("
                            + " SELECT VersionNo, UploadTime, COUNT(1) AS cnt, 'beta' AS src FROM dbo.PP_BetaRamp "
                            + " WHERE UploadUser=? GROUP BY VersionNo, UploadTime "
                            + " UNION ALL "
                            + " SELECT VersionNo, UploadTime, COUNT(1), 'yield' FROM dbo.PP_Yield "
                            + " WHERE UploadUser=? GROUP BY VersionNo, UploadTime "
                            + " UNION ALL "
                            + " SELECT VersionNo, UploadTime, COUNT(1), 'detail' FROM dbo.PP_ProdDetail "
                            + " WHERE UploadUser=? GROUP BY VersionNo, UploadTime"
                            + ") t GROUP BY VersionNo ORDER BY MAX(UploadTime) DESC",
                    user, user, user);
        } catch (Exception ignored) {
            // tables may not exist yet
        }
        return list;
    }

    private int countDistinct(String table, String user, String versionNo) {
        Integer n = jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT RowNo) FROM dbo." + table + " WHERE UploadUser=? AND VersionNo=?",
                Integer.class, user, versionNo);
        return n == null ? 0 : n;
    }

    private String latestUploadTime(String user, String versionNo) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT TOP 1 UploadTime FROM dbo.PP_BetaRamp WHERE UploadUser=? AND VersionNo=? ORDER BY UploadTime DESC",
                user, versionNo);
        if (rows.isEmpty()) {
            return null;
        }
        Object t = rows.get(0).get("UploadTime");
        return t == null ? null : String.valueOf(t);
    }

    private String resolveVersion(String user, String versionNo) {
        if (versionNo != null && !versionNo.trim().isEmpty()) {
            return versionNo.trim();
        }
        List<Map<String, Object>> versions = listVersions(user);
        if (versions.isEmpty()) {
            throw new IllegalArgumentException("暂无已上传版本，请先上传 Excel");
        }
        return String.valueOf(versions.get(0).get("VersionNo"));
    }

    private String requireUser(String viewer) {
        String user = viewer == null ? "" : viewer.trim();
        if (user.isEmpty()) {
            throw new IllegalArgumentException("未登录，无法操作投产需求计划");
        }
        return user;
    }
}
