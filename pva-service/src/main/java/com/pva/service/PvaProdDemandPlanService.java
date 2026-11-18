package com.pva.service;

import com.pva.PvaUploadAccess;
import com.pva.excel.PvaExcelBytes;
import com.pva.proddemand.PpBundledTemplate;
import com.pva.proddemand.PpPlanScope;
import com.pva.proddemand.PpProdDemandExporter;
import com.pva.proddemand.PpProdDemandImporter;
import com.pva.proddemand.PpGridSubmit;
import com.pva.proddemand.PpProdDetailDiff;
import com.pva.proddemand.PpProdDetailSubmitImporter;
import com.pva.proddemand.PpSheetBrowser;
import com.pva.proddemand.PpUploadTemplateStore;
import com.pva.proddemand.PpUploadVersion;
import com.pva.proddemand.PpWeekWindow;
import com.pva.proddemand.PpVersionCompare;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@Service
public class PvaProdDemandPlanService {

    private static final Logger log = LoggerFactory.getLogger(PvaProdDemandPlanService.class);

    private final JdbcTemplate jdbcTemplate;
    private final PvaViewAllService viewAllService;
    private final PpUploadTemplateStore templateStore;
    private final PpBundledTemplate bundledTemplate;
    private final PpProdDemandXlsmExporter xlsmExporter;

    public PvaProdDemandPlanService(JdbcTemplate jdbcTemplate, PvaViewAllService viewAllService,
                                    PpUploadTemplateStore templateStore, PpBundledTemplate bundledTemplate,
                                    PpProdDemandXlsmExporter xlsmExporter) {
        this.jdbcTemplate = jdbcTemplate;
        this.viewAllService = viewAllService;
        this.templateStore = templateStore;
        this.bundledTemplate = bundledTemplate;
        this.xlsmExporter = xlsmExporter;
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
            templateStore.trimStoredTemplate(user, versionNo, jdbcTemplate);
            return result;
        } finally {
            if (tmp != null && tmp.exists() && !tmp.delete()) {
                tmp.deleteOnExit();
            }
        }
    }

    public byte[] exportExcel(String viewer, String versionNo, String projectType, String compareVersionNo,
                              String scope) throws Exception {
        requireUser(viewer);
        String ver = resolveVersion(versionNo);
        String uploadUser = requireUploadUser(ver);
        long t0 = System.currentTimeMillis();
        log.info("pp export request viewer={} ver={} compare={} scope={} uploadUser={}",
                viewer, ver, compareVersionNo, scope, uploadUser);
        String mode = scope == null ? "full" : scope.trim().toLowerCase(Locale.ROOT);
        if ("pc".equals(mode) || "mine".equals(mode)) {
            String restrictPc = PpPlanScope.restrictPc(viewAllService, viewer);
            if (restrictPc == null || restrictPc.isEmpty()) {
                throw new IllegalArgumentException("看全部/上传账号请使用「全量导出」");
            }
            String stamp = PpPlanScope.exportStamp(viewer, ver);
            String latestNo = PpPlanScope.latestVersion(jdbcTemplate);
            boolean latest = latestNo != null && latestNo.equals(ver);
            java.time.LocalDate openFrom = latest ? PpWeekWindow.editableFrom(PpWeekWindow.today()) : null;
            // 个人页仅网页「Excel 导入提交」，不导出含宏 xlsm
            byte[] pc = new PpProdDemandExporter(jdbcTemplate, templateStore, bundledTemplate)
                    .exportPcDetail(uploadUser, ver, restrictPc, stamp, viewer, xlsmExporter, false, openFrom);
            log.info("pp export done scope=pc bytes={} ms={}", pc.length, System.currentTimeMillis() - t0);
            return pc;
        }
        byte[] bytes = new PpProdDemandExporter(jdbcTemplate, templateStore, bundledTemplate)
                .export(uploadUser, ver, projectType, compareVersionNo);
        log.info("pp export done scope={} bytes={} ms={}", mode, bytes.length, System.currentTimeMillis() - t0);
        return bytes;
    }

    public Map<String, Object> submitImportExcel(String viewer, String versionNo, MultipartFile file)
            throws Exception {
        String user = requireUser(viewer);
        if (!PpPlanScope.canPcSubmit(viewAllService, viewer)) {
            throw new IllegalArgumentException("看全部账号不能通过 PC 提交回导，请使用全量上传");
        }
        String restrictPc = PpPlanScope.restrictPc(viewAllService, viewer);
        if (restrictPc == null || restrictPc.isEmpty()) {
            throw new IllegalArgumentException("当前账号无法 PC 提交");
        }
        PpPlanScope.assertLatestVersion(jdbcTemplate, versionNo);
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请选择 Excel 文件");
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename();
        PvaExcelBytes.requireExcelFileName(name);
        rejectPersonalXlsmSubmit(name);
        File tmp = null;
        try {
            tmp = PvaExcelBytes.createImportTempFile(name);
            PvaExcelBytes.copyUploadToTemp(file, tmp);
            Map<String, Object> result;
            try (InputStream in = PvaExcelBytes.openExcelStream(tmp.toPath())) {
                result = new PpProdDetailSubmitImporter(jdbcTemplate)
                        .importWorkbook(user, restrictPc, versionNo, in, false);
            }
            return result;
        } finally {
            if (tmp != null && tmp.exists() && !tmp.delete()) {
                tmp.deleteOnExit();
            }
        }
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> submitJson(String viewer, String versionNo, Map<String, Object> body) {
        requireUser(viewer);
        if (!PpPlanScope.canPcSubmit(viewAllService, viewer)) {
            throw new IllegalArgumentException("看全部账号不能 Excel 宏提交，请使用全量上传");
        }
        throw new IllegalArgumentException("个人填写请使用网页「Excel 导入提交」上传 .xlsx，不支持 Excel 宏提交");
    }

    @SuppressWarnings("unchecked")
    public Map<String, Object> submitGrid(String viewer, Map<String, Object> body) {
        String user = requireUser(viewer);
        if (!PpPlanScope.canPcSubmit(viewAllService, viewer)) {
            throw new IllegalArgumentException("看全部账号不能网页提交，请使用全量上传");
        }
        String restrictPc = PpPlanScope.restrictPc(viewAllService, viewer);
        if (restrictPc == null || restrictPc.isEmpty()) {
            throw new IllegalArgumentException("当前账号无法提交");
        }
        String versionNo = body == null ? null : String.valueOf(body.getOrDefault("versionNo", "")).trim();
        String sheetKind = body == null ? null : String.valueOf(body.getOrDefault("sheetKind", "")).trim();
        PpPlanScope.assertLatestVersion(jdbcTemplate, versionNo);
        List<Map<String, Object>> changes = body == null ? null
                : (List<Map<String, Object>>) body.get("changes");
        List<Map<String, Object>> newRows = body == null ? null
                : (List<Map<String, Object>>) body.get("newRows");
        return new PpGridSubmit(jdbcTemplate).submit(user, restrictPc, versionNo, sheetKind, changes, newRows);
    }

    /** 与导出 Excel 一致的 Sheet 标签列表。 */
    public List<Map<String, Object>> sheetTabs(String viewer, String versionNo, boolean browseAll) {
        requireUser(viewer);
        String ver = resolveVersion(versionNo);
        String uploadUser = requireUploadUser(ver);
        String restrictPc = browseRestrictPc(viewer, browseAll);
        return new PpSheetBrowser(jdbcTemplate).listTabs(uploadUser, ver, restrictPc, !browseAll);
    }

    /** 当前 Sheet 表格数据（固定列 + 周期列）。 */
    public Map<String, Object> sheetData(String viewer, String versionNo, String sheetKey, Integer rowOffset,
                                         Integer rowLimit, String keyword, String compareVersionNo,
                                         boolean browseAll) {
        requireUser(viewer);
        String ver = resolveVersion(versionNo);
        String uploadUser = requireUploadUser(ver);
        String restrictPc = browseRestrictPc(viewer, browseAll);
        java.time.LocalDate openFrom = null;
        String latestNo = PpPlanScope.latestVersion(jdbcTemplate);
        boolean personalLatest = restrictPc != null && !restrictPc.isEmpty()
                && latestNo != null && latestNo.equals(ver);
        if (personalLatest) {
            openFrom = PpWeekWindow.editableFrom(PpWeekWindow.today());
        }
        Map<String, Object> data = new PpSheetBrowser(jdbcTemplate).loadSheet(uploadUser, ver, sheetKey, restrictPc,
                rowOffset, rowLimit, keyword, openFrom, compareVersionNo);
        data.put("versionEditable", Boolean.valueOf(personalLatest));
        data.put("editableFrom", openFrom == null ? "" : openFrom.toString());
        if (personalLatest && restrictPc != null && !restrictPc.isEmpty()) {
            data.put("detailProjectNames",
                    new java.util.ArrayList<>(PpPlanScope.detailProjectNamesForPc(jdbcTemplate, uploadUser, ver,
                            restrictPc)));
            data.put("detailProjectCodes",
                    new java.util.ArrayList<>(PpPlanScope.detailProjectCodesForPc(jdbcTemplate, uploadUser, ver,
                            restrictPc)));
        }
        data.put("sheetKey", sheetKey);
        data.put("versionNo", ver);
        return data;
    }

    public Map<String, Object> diff(String viewer, String versionNo, String compareVersionNo, boolean browseAll) {
        requireUser(viewer);
        String uploadUser = requireUploadUser(resolveVersion(versionNo));
        String cur = resolveVersion(versionNo);
        String prev = PpVersionCompare.resolve(jdbcTemplate, uploadUser, cur, compareVersionNo);
        String restrictPc = browseRestrictPc(viewer, browseAll);
        return new PpProdDetailDiff(jdbcTemplate).compute(uploadUser, cur, prev, restrictPc);
    }

    public Map<String, Object> meta(String viewer) {
        requireUser(viewer);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("currentVersion", PpUploadVersion.now());
        out.put("latestVersion", PpPlanScope.latestVersion(jdbcTemplate));
        out.put("versions", listVersions());
        out.put("projectTypes", projectTypesForLatestVersion());
        PpPlanScope.putScopeMeta(out, viewAllService, viewer);
        return out;
    }

    public Map<String, Object> preview(String viewer, String versionNo, boolean browseAll) {
        requireUser(viewer);
        String ver = resolveVersion(versionNo);
        String uploadUser = requireUploadUser(ver);
        String restrictPc = browseRestrictPc(viewer, browseAll);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("versionNo", ver);
        out.put("uploadUser", uploadUser);
        out.put("projectTypes", listProjectTypesWithCount(uploadUser, ver, null));
        out.put("yieldRows", countDistinct("PP_Yield", uploadUser, ver, null));
        out.put("detailRows", countDistinct("PP_ProdDetail", uploadUser, ver, restrictPc));
        out.put("browseAll", Boolean.valueOf(browseAll));
        out.put("uploadTime", latestUploadTime(uploadUser, ver));
        return out;
    }

    private String latestUploadUser() {
        return PpPlanScope.resolveUploadUser(jdbcTemplate, null);
    }

    private List<String> projectTypesForLatestVersion() {
        List<Map<String, Object>> versions = listVersions();
        if (versions.isEmpty()) {
            return new ArrayList<>();
        }
        String ver = String.valueOf(versions.get(0).get("VersionNo"));
        String uploadUser = PpPlanScope.uploadUserForVersion(jdbcTemplate, ver);
        if (uploadUser == null || uploadUser.isEmpty()) {
            return new ArrayList<>();
        }
        return listProjectTypesForVersion(uploadUser, ver);
    }

    private List<String> listProjectTypesForVersion(String uploadUser, String versionNo) {
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT DISTINCT ProjectType FROM dbo.PP_BetaRamp WHERE UploadUser=? AND VersionNo=? "
                            + " ORDER BY ProjectType",
                    uploadUser, versionNo);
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

    private List<Map<String, Object>> listProjectTypesWithCount(String uploadUser, String versionNo,
                                                                String restrictPc) {
        try {
            String pcSql = pcFilterSql(restrictPc, "AND ");
            List<Object> args = new ArrayList<>();
            args.add(uploadUser);
            args.add(versionNo);
            addPcArg(args, restrictPc);
            return jdbcTemplate.queryForList(
                    "SELECT ProjectType, COUNT(DISTINCT RowNo) AS Rows, COUNT(1) AS Cells "
                            + "FROM dbo.PP_BetaRamp WHERE UploadUser=? AND VersionNo=? " + pcSql
                            + "GROUP BY ProjectType ORDER BY ProjectType",
                    args.toArray());
        } catch (Exception ignored) {
            return new ArrayList<>();
        }
    }

    private List<Map<String, Object>> listVersions() {
        List<Map<String, Object>> list = new ArrayList<>();
        try {
            list = jdbcTemplate.queryForList(
                    "SELECT VersionNo, MAX(UploadTime) AS UploadTime, "
                            + "SUM(CASE WHEN src='beta' THEN cnt ELSE 0 END) AS betaCells, "
                            + "SUM(CASE WHEN src='yield' THEN cnt ELSE 0 END) AS yieldCells, "
                            + "SUM(CASE WHEN src='detail' THEN cnt ELSE 0 END) AS detailCells "
                            + "FROM ("
                            + " SELECT VersionNo, MAX(UploadTime) AS UploadTime, COUNT(1) AS cnt, 'beta' AS src "
                            + "FROM dbo.PP_BetaRamp GROUP BY VersionNo "
                            + " UNION ALL "
                            + " SELECT VersionNo, MAX(UploadTime), COUNT(1), 'yield' FROM dbo.PP_Yield GROUP BY VersionNo "
                            + " UNION ALL "
                            + " SELECT VersionNo, MAX(UploadTime), COUNT(1), 'detail' FROM dbo.PP_ProdDetail GROUP BY VersionNo "
                            + ") t GROUP BY VersionNo ORDER BY VersionNo DESC");
        } catch (Exception ignored) {
            // tables may not exist yet
        }
        return list;
    }

    private int countDistinct(String table, String uploadUser, String versionNo, String restrictPc) {
        String pcSql = pcFilterSql(restrictPc, "AND ");
        List<Object> args = new ArrayList<>();
        args.add(uploadUser);
        args.add(versionNo);
        addPcArg(args, restrictPc);
        Integer n = jdbcTemplate.queryForObject(
                "SELECT COUNT(DISTINCT RowNo) FROM dbo." + table + " WHERE UploadUser=? AND VersionNo=? " + pcSql,
                Integer.class, args.toArray());
        return n == null ? 0 : n;
    }

    private static String pcFilterSql(String restrictPc, String prefix) {
        if (restrictPc == null) {
            return "";
        }
        if (restrictPc.isEmpty()) {
            return prefix + "1=0 ";
        }
        return prefix + "LOWER(LTRIM(RTRIM(ISNULL(PC, N'')))) = ? ";
    }

    private static void addPcArg(List<Object> args, String restrictPc) {
        if (restrictPc != null && !restrictPc.isEmpty()) {
            args.add(restrictPc.trim().toLowerCase(Locale.ROOT));
        }
    }

    private String latestUploadTime(String uploadUser, String versionNo) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT TOP 1 UploadTime FROM dbo.PP_BetaRamp WHERE UploadUser=? AND VersionNo=? ORDER BY UploadTime DESC",
                uploadUser, versionNo);
        if (rows.isEmpty()) {
            return null;
        }
        Object t = rows.get(0).get("UploadTime");
        return t == null ? null : String.valueOf(t);
    }

    private String resolveVersion(String versionNo) {
        if (versionNo != null && !versionNo.trim().isEmpty()) {
            return versionNo.trim();
        }
        List<Map<String, Object>> versions = listVersions();
        if (versions.isEmpty()) {
            throw new IllegalArgumentException("暂无已上传版本，请先上传 Excel");
        }
        return String.valueOf(versions.get(0).get("VersionNo"));
    }

    private String requireUploadUser(String versionNo) {
        String user = PpPlanScope.uploadUserForVersion(jdbcTemplate, versionNo);
        if (user == null || user.isEmpty()) {
            throw new IllegalArgumentException("版本 " + versionNo + " 尚无投产明细数据");
        }
        return user;
    }

    private String requireUser(String viewer) {
        String user = viewer == null ? "" : viewer.trim();
        if (user.isEmpty()) {
            throw new IllegalArgumentException("未登录，无法操作投产需求计划");
        }
        return user;
    }

    /** 与汇总上传相同的扩展名规则，另禁 .xlsm（个人不用宏提交）。 */
    private static void rejectPersonalXlsmSubmit(String originalName) {
        if (originalName != null && originalName.toLowerCase(Locale.ROOT).endsWith(".xlsm")) {
            throw new IllegalArgumentException("个人提交请用网页「Excel 导入提交」上传 .xlsx / .xls，不支持含宏 .xlsm");
        }
    }

    /** 汇总页 browse=all：全版本只读浏览，不按 PC 裁剪。 */
    private String browseRestrictPc(String viewer, boolean browseAll) {
        if (browseAll) {
            return null;
        }
        return PpPlanScope.restrictPc(viewAllService, viewer);
    }
}
