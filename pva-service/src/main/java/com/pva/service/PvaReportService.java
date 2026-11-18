package com.pva.service;

import com.pva.PvaMcScope;
import com.pva.excel.CellValues;
import com.pva.excel.ColumnDef;
import com.pva.excel.PvaExportStyles;
import com.pva.excel.PvaInventoryExportColumnOutline;
import com.pva.excel.PvaOpoExportColumnOutline;
import com.pva.excel.PvaOriginalLayout;
import com.pva.excel.PvaStockKind;
import com.pva.excel.PvaTableRegistry;
import com.pva.excel.TableSpec;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.math.BigDecimal;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.Set;
import java.time.LocalDate;
import java.time.temporal.WeekFields;
import java.sql.Timestamp;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Lazy;

@Service
public class PvaReportService {

    private static final Logger log = LoggerFactory.getLogger(PvaReportService.class);
    private static final int DISPLAY_LIMIT = 200;
    private static final Pattern PLAIN_NUMBER = Pattern.compile("-?\\d+(\\.\\d+)?");
    /** WIP 项目代码即项目号，按项目清单 ProjectNo / ProjectCode / ProjectAlias / 项目名称 匹配。 */
    private static final String WIP_PROJECT_APPLY =
            "OUTER APPLY (SELECT TOP 1 ProjectNo, ProjectName, Mc, Pdm2, ProductGroup4 "
                    + "FROM dbo.PVA_ProjectList "
                    + "WHERE LTRIM(RTRIM(ProjectNo)) = LTRIM(RTRIM(w.ProjectCode)) "
                    + "   OR LTRIM(RTRIM(ProjectCode)) = LTRIM(RTRIM(w.ProjectCode)) "
                    + "   OR LTRIM(RTRIM(ProjectAlias)) = LTRIM(RTRIM(w.ProjectCode)) "
                    + "   OR (NULLIF(LTRIM(RTRIM(w.ProjectName)), N'') IS NOT NULL "
                    + "       AND LTRIM(RTRIM(ProjectName)) = LTRIM(RTRIM(w.ProjectName))) "
                    + "ORDER BY CASE "
                    + "  WHEN LTRIM(RTRIM(ProjectNo)) = LTRIM(RTRIM(w.ProjectCode)) THEN 0 "
                    + "  WHEN LTRIM(RTRIM(ProjectCode)) = LTRIM(RTRIM(w.ProjectCode)) THEN 1 "
                    + "  WHEN LTRIM(RTRIM(ProjectAlias)) = LTRIM(RTRIM(w.ProjectCode)) THEN 2 "
                    + "  ELSE 3 END) pl ";
    private static final List<String> FEE_TOTAL_CHILDREN = Arrays.asList(
            "实验类（实验工单/快速验证/超快验证/一次性辅助料）",
            "DPA/PVT领料", "ECX 报废", "MFG charge", "WaferQual",
            "分/盘/开/搭/取/样品/外/外", "辅耗材", "胶水", "二供领料（器件中心二供）");
    private static final List<String> SPECIAL_TOTAL_CHILDREN = Arrays.asList(
            "DPA/PVT领料", "ECX 报废", "MFG charge", "WaferQual",
            "分/盘/开/搭/取/样品/外/外", "辅耗材", "胶水", "二供领料（器件中心二供）", "暂估待产出");
    private static final List<String> ISSUE_TOTAL_CHILDREN = Arrays.asList(
            "费用类-合计", "实验类（实验工单/快速验证/超快验证/一次性辅助料）",
            "DPA/PVT领料", "ECX 报废", "MFG charge", "WaferQual",
            "分/盘/开/搭/取/样品/外/外", "辅耗材", "胶水", "二供领料（器件中心二供）",
            "账面值 生产类-待入库", "生产类-发料值", "生产类-发料", "SAP工单-发料",
            "生产类-暂估损失", "实验类-发料值");
    private static final List<String> STOCK_TOTAL_CHILDREN = Arrays.asList(
            "原材料库存价值", "半成品库存价值", "成品库存价值");
    private static final List<String> VALUE_TOTAL_CHILDREN = Arrays.asList(
            "库存总价值", "WIP价值", "OPO价值");
    private static final List<String> CONSUME_CHILDREN = Arrays.asList(
            "库存 无法消耗", "库存 缓慢消耗", "库存 正常消耗");
    /** 导出列序：正常消耗作折叠母列（与页面 stub 一致），明细在右侧。 */
    private static final List<String> CONSUME_OUTLINE_CHILDREN = Arrays.asList(
            "库存 无法消耗", "库存 缓慢消耗");

    private static final List<ReportSpec> REPORTS = Arrays.asList(
            new ReportSpec("analysisSummary", "分析汇总-PDM", null, true, null),
            new ReportSpec("classificationSummary", "分类汇总", null, true, null),
            new ReportSpec("consumeAnalysis", "物耗透视", null, true, null),
            new ReportSpec("inventory", "SAP库存值明细", "PVA_RdInventory", true, null),
            new ReportSpec("rdConsume", "研发物料消耗", "PVA_RdConsume", true, null),
            new ReportSpec("opo", "OPO明细", "PVA_Opo", true, null),
            new ReportSpec("wip", "WIP明细", "PVA_Wip", true, null),
            new ReportSpec("doWip", "DO工单明细", null, true,
                    "SELECT p.ProjectLookup, d.* "
                            + "FROM dbo.PVA_DoWip d "
                            + "OUTER APPLY (SELECT TOP 1 ProjectName AS ProjectLookup "
                            + "FROM dbo.PVA_DoWipProject p "
                            + "WHERE p.MaterialGroup1 = d.MaterialGroup1) p "
                            + "WHERE d.VersionNo = ?"),
            new ReportSpec("doWipProject", "DO工单对应项目", "PVA_DoWipProject", false, null),
            new ReportSpec("projectList", "项目清单", "PVA_ProjectList", false, null),
            new ReportSpec("projectBudget", "项目预算", "PVA_ProjectBudget", false, null),
            new ReportSpec("pr", "PR", "PVA_Pr", false, null)
    );

    private final JdbcTemplate jdbcTemplate;
    private final PvaMtrProjectRepository mtrProjectRepository;
    private final PvaInventoryRuleService inventoryRuleService;
    private final PvaViewAllService viewAllService;
    private final PvaImportService importService;
    private final Map<String, PvaWorkbookLogic.Facts> factsByVersion = new HashMap<String, PvaWorkbookLogic.Facts>();
    private volatile boolean materialProjectNosResolved;
    private volatile Map<String, Map<String, String>> cachedProjectInfos;
    private volatile Map<String, MaterialFieldRef> cachedCategoryByField;
    private volatile Map<String, String> cachedCategoryDescByFieldCat;
    private volatile Map<String, String> cachedOwnershipByPlantWh;
    private volatile Map<String, String> cachedCategoryByGroupCode;
    private volatile Map<String, String> cachedCategoryByGroupDesc;

    private static final class OpoMasterCategoryRef {
        final String categoryL3;
        final String materialGroup1;
        final String purchaseGroup;

        OpoMasterCategoryRef(String categoryL3, String materialGroup1, String purchaseGroup) {
            this.categoryL3 = categoryL3 == null ? "" : categoryL3.trim();
            this.materialGroup1 = materialGroup1 == null ? "" : materialGroup1.trim();
            this.purchaseGroup = purchaseGroup == null ? "" : purchaseGroup.trim();
        }
    }

    private static final class OpoCategoryContext {
        final Map<String, String> prevCategoryByMat;
        final Map<String, OpoMasterCategoryRef> masterByMat;
        final Map<String, String> categoryByGroupCode;
        final Map<String, String> categoryByGroupDesc;

        OpoCategoryContext(Map<String, String> prevCategoryByMat,
                           Map<String, OpoMasterCategoryRef> masterByMat,
                           Map<String, String> categoryByGroupCode,
                           Map<String, String> categoryByGroupDesc) {
            this.prevCategoryByMat = prevCategoryByMat;
            this.masterByMat = masterByMat;
            this.categoryByGroupCode = categoryByGroupCode;
            this.categoryByGroupDesc = categoryByGroupDesc;
        }
    }

    private static final class MaterialFieldRef {
        final String categoryName;
        final String materialCategoryDesc;
        final String materialGroupCode;
        final String materialGroupDesc;

        MaterialFieldRef(String categoryName, String materialCategoryDesc,
                         String materialGroupCode, String materialGroupDesc) {
            this.categoryName = categoryName;
            this.materialCategoryDesc = materialCategoryDesc;
            this.materialGroupCode = materialGroupCode;
            this.materialGroupDesc = materialGroupDesc;
        }
    }

    public PvaReportService(@Qualifier("jdbcTemplate") JdbcTemplate jdbcTemplate,
                            PvaMtrProjectRepository mtrProjectRepository,
                            PvaInventoryRuleService inventoryRuleService,
                            PvaViewAllService viewAllService,
                            @Lazy PvaImportService importService) {
        this.jdbcTemplate = jdbcTemplate;
        this.mtrProjectRepository = mtrProjectRepository;
        this.inventoryRuleService = inventoryRuleService;
        this.viewAllService = viewAllService;
        this.importService = importService;
    }

    public List<Map<String, String>> reports() {
        List<Map<String, String>> result = new ArrayList<>();
        for (ReportSpec spec : REPORTS) {
            if (!isVisibleWorkbookSheet(spec)) {
                continue;
            }
            Map<String, String> item = new LinkedHashMap<>();
            item.put("key", spec.key);
            item.put("label", spec.label);
            item.put("tableName", spec.tableName);
            result.add(item);
        }
        return result;
    }

    public ReportData query(String reportKey, String versionNo, int limit) {
        return query(reportKey, versionNo, limit, null);
    }

    public ReportData query(String reportKey, String versionNo, int limit, String mc) {
        boolean allProjects = "projectList".equals(reportKey);
        return queryInternal(reportKey, versionNo, false, mc, allProjects);
    }

    /** 季度报告 / 锁板同步：全量 workbook 行，不按 MC 过滤（与登录无关）。 */
    public ReportData queryForSystemSync(String reportKey, String versionNo) {
        return queryInternal(reportKey, versionNo, true, null, true);
    }

    /** 季度报告库存页同步：全量分析/分类汇总行（保留 _level 等内部字段）。 */
    List<Map<String, Object>> workbookSummaryRows(String reportKey, String versionNo) {
        ReportData data = queryForSystemSync(reportKey, versionNo);
        return data == null || data.rows == null ? List.of() : data.rows;
    }

    private ReportData queryInternal(String reportKey, String versionNo, boolean forExport) {
        return queryInternal(reportKey, versionNo, forExport, null, false);
    }

    private ReportData queryInternal(String reportKey, String versionNo, boolean forExport, String mc) {
        return queryInternal(reportKey, versionNo, forExport, mc, false);
    }

    /**
     * @param ignoreMcScope true 时不按 MC 过滤（库存导出「项目清单」参考表用）
     */
    private ReportData queryInternal(String reportKey, String versionNo, boolean forExport, String mc,
                                     boolean ignoreMcScope) {
        String restrictMc = ignoreMcScope ? null : viewAllService.restrictMc(mc);
        ReportSpec spec = require(reportKey);
        if (isWorkbookSummary(spec) || isPivotAnalysis(spec)) {
            PvaWorkbookLogic.Facts facts = loadFacts(versionNo);
            if ("classificationSummary".equals(spec.key)) {
                return PvaWorkbookLogic.classification(spec.label, facts, forExport, restrictMc);
            }
            if ("analysisSummary".equals(spec.key)) {
                return PvaWorkbookLogic.analysis(spec.label, facts, forExport, restrictMc);
            }
            return new PvaReportService.ReportData(spec.key, spec.label,
                    PvaWorkbookLogic.pivots(spec.key, facts, forExport, restrictMc));
        }
        if (spec.querySql != null) {
            Object[] parameters = "analysisSummary".equals(spec.key)
                    ? new Object[]{versionNo, versionNo, versionNo}
                    : new Object[]{versionNo};
            List<Map<String, Object>> allRows = jdbcTemplate.queryForList(
                    spec.querySql, parameters);
            List<String> columns = allRows.isEmpty()
                    ? new ArrayList<String>() : new ArrayList<String>(allRows.get(0).keySet());
            hideInternalColumns(columns);
            int rowLimit = isSummary(spec) || forExport
                    ? allRows.size() : Math.min(DISPLAY_LIMIT, allRows.size());
            List<Map<String, Object>> limited = new ArrayList<Map<String, Object>>(allRows.subList(0, rowLimit));
            enrichDetailRows(spec.key, limited, versionNo, forExport);
            applyReportObMerge(spec.key, limited);
            LocalizedTable localized = localize(spec.key, columns, limited);
            return new ReportData(spec.key, spec.label, localized.columns,
                    filterRowsByMc(localized.rows, restrictMc));
        }
        List<String> columns = jdbcTemplate.queryForList(
                "SELECT name FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo." + spec.tableName
                        + "') ORDER BY column_id", String.class);
        if (columns.isEmpty()) {
            if ("rdConsume".equals(spec.key) || "projectBudget".equals(spec.key)) {
                return new ReportData(spec.key, spec.label,
                        new ArrayList<String>(), new ArrayList<Map<String, Object>>());
            }
            throw new IllegalArgumentException("表不存在或没有权限读取: " + spec.tableName);
        }
        int top = forExport || restrictMc != null ? 1000000 : DISPLAY_LIMIT;
        String sql = "SELECT TOP " + top + " * FROM dbo." + spec.tableName;
        if (spec.versioned) {
            sql += " WHERE LTRIM(RTRIM(CONVERT(varchar(20), VersionNo))) = ?";
        }
        sql += " ORDER BY (SELECT 0)";
        List<Map<String, Object>> rows = spec.versioned
                ? jdbcTemplate.queryForList(sql, normalizeVersionNo(versionNo))
                : jdbcTemplate.queryForList(sql);
        enrichDetailRows(spec.key, rows, versionNo, forExport);
        applyReportObMerge(spec.key, rows);
        rows = filterRowsByMc(rows, restrictMc);
        if (!forExport && rows.size() > DISPLAY_LIMIT) {
            rows = new ArrayList<Map<String, Object>>(rows.subList(0, DISPLAY_LIMIT));
        }
        hideInternalColumns(columns);
        LocalizedTable localized = localize(spec.key, columns, rows);
        return new ReportData(spec.key, spec.label, localized.columns, localized.rows);
    }

    public byte[] export(String reportKey, String versionNo, int limit) throws Exception {
        return export(reportKey, versionNo, limit, null);
    }

    public byte[] export(String reportKey, String versionNo, int limit, String mc) throws Exception {
        ReportData data = queryInternal(reportKey, versionNo, true, mc);
        SXSSFWorkbook workbook = new SXSSFWorkbook(1000);
        workbook.setForceFormulaRecalculation(true);
        workbook.setCompressTempFiles(true);
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            writeSheet(workbook, data, versionNo, PvaExportStyles.create(workbook));
            workbook.write(output);
            return output.toByteArray();
        } finally {
            // SXSSF writes large exports to temporary files; clean them immediately.
            workbook.close();
            workbook.dispose();
        }
    }

    public byte[] exportAll(String versionNo) throws Exception {
        return exportAll(versionNo, null);
    }

    public byte[] exportAll(String versionNo, String mc) throws Exception {
        SXSSFWorkbook workbook = new SXSSFWorkbook(1000);
        workbook.setForceFormulaRecalculation(true);
        workbook.setCompressTempFiles(true);
        try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            PvaExportStyles styles = PvaExportStyles.create(workbook);
            for (ReportSpec spec : REPORTS) {
                if (!isVisibleWorkbookSheet(spec)) {
                    continue;
                }
                writeSheet(workbook, queryInternal(spec.key, versionNo, true, mc), versionNo, styles);
            }
            workbook.write(output);
            return output.toByteArray();
        } finally {
            workbook.close();
            workbook.dispose();
        }
    }

    /** 维护页：原材料只留给项目 MC，成品/半成品只留给项目 PC。 */
    private List<Map<String, Object>> filterRowsByStockRole(List<Map<String, Object>> rows, String restrictMc,
                                                            boolean opo) {
        if (restrictMc == null || rows == null || rows.isEmpty()) {
            return rows;
        }
        List<Map<String, Object>> kept = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : rows) {
            String kind = opo ? PvaStockKind.ofOpoRow(row) : inventoryStockKind(row);
            if (PvaMcScope.allowsStockRole(restrictMc, PvaMcScope.rowMc(row), PvaMcScope.rowPc(row), kind)) {
                kept.add(row);
            }
        }
        return kept;
    }

    private static String inventoryStockKind(Map<String, Object> row) {
        String labeled = row == null ? "" : String.valueOf(row.get("物料分类") == null ? "" : row.get("物料分类")).trim();
        if (PvaStockKind.RAW.equals(labeled) || PvaStockKind.SEMI.equals(labeled) || PvaStockKind.FINISHED.equals(labeled)) {
            return labeled;
        }
        return PvaStockKind.of(row);
    }

    private List<Map<String, Object>> filterRowsByMc(List<Map<String, Object>> rows, String restrictMc) {
        if (restrictMc == null || rows == null || rows.isEmpty()) {
            return rows;
        }
        Set<String> projectKeys = restrictMc.isEmpty() ? Collections.<String>emptySet() : projectKeysOfMc(restrictMc);
        List<Map<String, Object>> kept = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : rows) {
            if (PvaMcScope.rowAllowed(row, restrictMc, projectKeys)) {
                kept.add(row);
            }
        }
        return kept;
    }

    private Set<String> projectKeysOfMc(String mc) {
        Set<String> keys = new HashSet<String>();
        if (mc == null || mc.isEmpty()) {
            return keys;
        }
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT ProjectNo, ProjectName, ProjectNameMerged, ProjectCode, ProjectAlias "
                            + "FROM dbo.PVA_ProjectList WHERE LTRIM(RTRIM(Mc)) = ? "
                            + "OR LTRIM(RTRIM(ISNULL(Pc, N''))) = ?",
                    mc, mc);
            for (Map<String, Object> row : rows) {
                addProjectKey(keys, row.get("ProjectNo"));
                addProjectKey(keys, row.get("ProjectName"));
                addProjectKey(keys, row.get("ProjectNameMerged"));
                addProjectKey(keys, row.get("ProjectCode"));
                addProjectKey(keys, row.get("ProjectAlias"));
            }
        } catch (Exception ignored) {
            return keys;
        }
        return keys;
    }

    private static void addProjectKey(Set<String> keys, Object value) {
        if (value == null) {
            return;
        }
        String text = String.valueOf(value).trim();
        if (!text.isEmpty() && !"NA".equalsIgnoreCase(text)) {
            keys.add(text.toUpperCase(java.util.Locale.ROOT));
        }
    }

    private boolean isVisibleWorkbookSheet(ReportSpec spec) {
        return "analysisSummary".equals(spec.key)
                || "classificationSummary".equals(spec.key)
                || "inventory".equals(spec.key)
                || "opo".equals(spec.key)
                || "wip".equals(spec.key)
                || "doWip".equals(spec.key)
                || "doWipProject".equals(spec.key)
                || "projectList".equals(spec.key);
    }

    private boolean isSummary(ReportSpec spec) {
        return "analysisSummary".equals(spec.key)
                || "classificationSummary".equals(spec.key);
    }

    private boolean isWorkbookSummary(ReportSpec spec) {
        return "analysisSummary".equals(spec.key)
                || "classificationSummary".equals(spec.key);
    }

    private boolean isPivotAnalysis(ReportSpec spec) {
        return "consumeAnalysis".equals(spec.key);
    }

    public void clearFactsCache() {
        synchronized (factsByVersion) {
            factsByVersion.clear();
        }
        materialProjectNosResolved = false;
        cachedProjectInfos = null;
        clearReferenceDataCache();
        inventoryRuleService.clearContextCache();
        importService.clearProjectMatchCache();
    }

    public void clearReferenceDataCache() {
        cachedCategoryByField = null;
        cachedCategoryDescByFieldCat = null;
        cachedCategoryByGroupCode = null;
        cachedCategoryByGroupDesc = null;
        cachedOwnershipByPlantWh = null;
    }

    /** 仅失效指定版本缓存，避免多人并行导入时互相清空全量缓存。 */
    public void clearFactsCacheForVersion(String versionNo) {
        String key = versionNo == null ? "" : versionNo.trim();
        synchronized (factsByVersion) {
            factsByVersion.remove(key);
        }
    }

    /**
     * 库存维护页专用：读库后补项目/规则，再按 MC 过滤。导出与列表共用，保证一致。
     */
    public List<Map<String, Object>> queryInventoryEditRows(String mc, String versionNo, boolean forExport) {
        String restrictMc = viewAllService.inventoryEditRestrictMc(mc);
        List<Map<String, Object>> rows = loadInventoryRowsRaw(versionNo, restrictMc);
        if (restrictMc != null) {
            Set<String> projectKeys = projectKeysOfMc(restrictMc);
            rows = preFilterInventoryByMc(rows, restrictMc, projectKeys);
        }
        enrichDetailRows("inventory", rows, versionNo, forExport);
        if (restrictMc == null && !viewAllService.isInventoryReviewer(mc)) {
            List<Map<String, Object>> matchedOnly = new ArrayList<Map<String, Object>>();
            for (Map<String, Object> row : rows) {
                if (hasAssignedProject(row)) {
                    matchedOnly.add(row);
                }
            }
            rows = matchedOnly;
        }
        rows = filterRowsByMc(rows, restrictMc);
        rows = filterRowsByStockRole(rows, restrictMc, false);
        PvaInventoryEditService.sortForeignSubmitFirst(rows);
        return rows;
    }

    /** 仅对指定行做与维护页/导出一致的内存补全，不加载整表。 */
    public void enrichInventoryEditRowMaps(List<Map<String, Object>> rows, String versionNo, boolean forExport) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        enrichDetailRows("inventory", rows, versionNo, forExport);
    }

    /**
     * OPO MC 维护页：读库后补项目，再按 MC/PC 过滤（逻辑与库存维护一致）。
     */
    public List<Map<String, Object>> queryOpoEditRows(String mc, String versionNo, boolean forExport) {
        String restrictMc = viewAllService.inventoryEditRestrictMc(mc);
        List<Map<String, Object>> rows = loadOpoRowsRaw(versionNo, restrictMc);
        if (restrictMc != null) {
            Set<String> projectKeys = projectKeysOfMc(restrictMc);
            rows = preFilterInventoryByMc(rows, restrictMc, projectKeys);
        }
        enrichDetailRows("opo", rows, versionNo, forExport);
        if (restrictMc == null && !viewAllService.isInventoryReviewer(mc)) {
            List<Map<String, Object>> matchedOnly = new ArrayList<Map<String, Object>>();
            for (Map<String, Object> row : rows) {
                if (hasAssignedProject(row)) {
                    matchedOnly.add(row);
                }
            }
            rows = matchedOnly;
        }
        rows = filterRowsByMc(rows, restrictMc);
        rows = filterRowsByStockRole(rows, restrictMc, true);
        PvaOpoEditService.sortForeignSubmitFirst(rows);
        return rows;
    }

    /** 仅对指定 OPO 行做与维护页/导出一致的内存补全。 */
    public void enrichOpoEditRowMaps(List<Map<String, Object>> rows, String versionNo, boolean forExport) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        enrichDetailRows("opo", rows, versionNo, forExport);
    }

    private List<Map<String, Object>> loadOpoRowsRaw(String versionNo, String restrictMc) {
        String version = normalizeVersionNo(versionNo);
        if (restrictMc != null && restrictMc.isEmpty()) {
            return new ArrayList<Map<String, Object>>();
        }
        if (restrictMc == null) {
            return jdbcTemplate.queryForList(
                    "SELECT * FROM dbo.PVA_Opo WITH (NOLOCK) "
                            + "WHERE LTRIM(RTRIM(CONVERT(varchar(20), VersionNo))) = ?",
                    version);
        }
        Set<String> projectKeys = projectKeysOfMc(restrictMc);
        StringBuilder sql = new StringBuilder(
                "SELECT * FROM dbo.PVA_Opo WITH (NOLOCK) "
                        + "WHERE LTRIM(RTRIM(CONVERT(varchar(20), VersionNo))) = ? "
                        + "AND ((NULLIF(LTRIM(RTRIM(ISNULL(ProjectName, N''))), N'') IS NULL "
                        + "AND NULLIF(LTRIM(RTRIM(ISNULL(ProjectNo, N''))), N'') IS NULL)");
        List<Object> args = new ArrayList<Object>();
        args.add(version);
        if (!projectKeys.isEmpty()) {
            sql.append(" OR UPPER(LTRIM(RTRIM(ISNULL(ProjectNo, N'')))) IN (");
            appendSqlInPlaceholders(sql, projectKeys.size());
            sql.append(") OR UPPER(LTRIM(RTRIM(ISNULL(ProjectName, N'')))) IN (");
            appendSqlInPlaceholders(sql, projectKeys.size());
            sql.append(")");
            for (String key : projectKeys) {
                args.add(key);
            }
            for (String key : projectKeys) {
                args.add(key);
            }
        }
        sql.append(")");
        return jdbcTemplate.queryForList(sql.toString(), args.toArray());
    }

    private volatile List<String> opoEditColumnNames;

    private List<String> cachedOpoEditColumnNames() {
        List<String> cached = opoEditColumnNames;
        if (cached != null) {
            return cached;
        }
        List<String> columns = jdbcTemplate.queryForList(
                "SELECT name FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo.PVA_Opo') "
                        + "ORDER BY column_id", String.class);
        hideInternalColumns(columns);
        opoEditColumnNames = columns;
        return columns;
    }

    public ReportData queryOpoEditReport(String mc, String versionNo, boolean forExport,
                                         List<Map<String, Object>> preloadedRows) {
        List<Map<String, Object>> rows = preloadedRows != null
                ? preloadedRows
                : queryOpoEditRows(mc, versionNo, forExport);
        LocalizedTable localized = localize("opo", cachedOpoEditColumnNames(), rows);
        return new ReportData("opo", "OPO明细", localized.columns, localized.rows);
    }

    public void writeOpoEditExportSheet(Workbook workbook, String sheetName, String mc, String versionNo,
                                        Set<String> highlightHeaders, Set<String> excludeHeaders,
                                        List<Map<String, Object>> preloadedRows, int reservedTopRows)
            throws Exception {
        ReportData data = queryOpoEditReport(mc, versionNo, false, preloadedRows);
        Sheet sheet = workbook.getSheet(sheetName);
        if (sheet == null) {
            throw new IllegalArgumentException("缺少 sheet: " + sheetName);
        }
        writeSheet(workbook, sheet, data, versionNo, PvaExportStyles.create(workbook),
                highlightHeaders, excludeHeaders, reservedTopRows);
    }

    private boolean hasAssignedProject(Map<String, Object> row) {
        return !isBlankOrNa(stringValue(row.get("ProjectNo")))
                || !isBlankOrNa(stringValue(row.get("ProjectName")))
                || !isBlankOrNa(stringValue(row.get("项目")))
                || !isBlankOrNa(stringValue(row.get("项目号")));
    }

    private List<Map<String, Object>> loadInventoryRowsRaw(String versionNo, String restrictMc) {
        String version = normalizeVersionNo(versionNo);
        if (restrictMc != null && restrictMc.isEmpty()) {
            return new ArrayList<Map<String, Object>>();
        }
        if (restrictMc == null) {
            return jdbcTemplate.queryForList(
                    "SELECT * FROM dbo.PVA_RdInventory WITH (NOLOCK) "
                            + "WHERE LTRIM(RTRIM(CONVERT(varchar(20), VersionNo))) = ?",
                    version);
        }
        Set<String> projectKeys = projectKeysOfMc(restrictMc);
        StringBuilder sql = new StringBuilder(
                "SELECT * FROM dbo.PVA_RdInventory WITH (NOLOCK) "
                        + "WHERE LTRIM(RTRIM(CONVERT(varchar(20), VersionNo))) = ? "
                        + "AND ((NULLIF(LTRIM(RTRIM(ISNULL(ProjectName, N''))), N'') IS NULL "
                        + "AND NULLIF(LTRIM(RTRIM(ISNULL(ProjectNo, N''))), N'') IS NULL)");
        List<Object> args = new ArrayList<Object>();
        args.add(version);
        if (!projectKeys.isEmpty()) {
            sql.append(" OR UPPER(LTRIM(RTRIM(ISNULL(ProjectNo, N'')))) IN (");
            appendSqlInPlaceholders(sql, projectKeys.size());
            sql.append(") OR UPPER(LTRIM(RTRIM(ISNULL(ProjectName, N'')))) IN (");
            appendSqlInPlaceholders(sql, projectKeys.size());
            sql.append(")");
            for (String key : projectKeys) {
                args.add(key);
            }
            for (String key : projectKeys) {
                args.add(key);
            }
        }
        sql.append(")");
        return jdbcTemplate.queryForList(sql.toString(), args.toArray());
    }

    private static void appendSqlInPlaceholders(StringBuilder sql, int count) {
        for (int i = 0; i < count; i++) {
            if (i > 0) {
                sql.append(", ");
            }
            sql.append("?");
        }
    }

    private volatile List<String> inventoryEditColumnNames;

    private List<String> cachedInventoryEditColumnNames() {
        List<String> cached = inventoryEditColumnNames;
        if (cached != null) {
            return cached;
        }
        List<String> columns = jdbcTemplate.queryForList(
                "SELECT name FROM sys.columns WHERE object_id = OBJECT_ID(N'dbo.PVA_RdInventory') "
                        + "ORDER BY column_id", String.class);
        hideInternalColumns(columns);
        inventoryEditColumnNames = columns;
        return columns;
    }

    public ReportData queryInventoryEditReport(String mc, String versionNo, boolean forExport) {
        return queryInventoryEditReport(mc, versionNo, forExport, null);
    }

    public ReportData queryInventoryEditReport(String mc, String versionNo, boolean forExport,
                                               List<Map<String, Object>> preloadedRows) {
        List<Map<String, Object>> rows = preloadedRows != null
                ? preloadedRows
                : queryInventoryEditRows(mc, versionNo, forExport);
        LocalizedTable localized = localize("inventory", cachedInventoryEditColumnNames(), rows);
        return new ReportData("inventory", "SAP库存值明细", localized.columns, localized.rows);
    }

    public void writeInventoryEditExportSheet(Workbook workbook, String sheetName, String mc, String versionNo,
                                              Set<String> highlightHeaders, Set<String> excludeHeaders)
            throws Exception {
        writeInventoryEditExportSheet(workbook, sheetName, mc, versionNo, highlightHeaders, excludeHeaders, null);
    }

    public void writeInventoryEditExportSheet(Workbook workbook, String sheetName, String mc, String versionNo,
                                              Set<String> highlightHeaders, Set<String> excludeHeaders,
                                              List<Map<String, Object>> preloadedRows)
            throws Exception {
        writeInventoryEditExportSheet(workbook, sheetName, mc, versionNo, highlightHeaders, excludeHeaders,
                preloadedRows, 0);
    }

    /**
     * @param reservedTopRows 预留顶部行数（xlsm 提交版为 2：第 1 行按钮、第 2 行英文字段名），表头从该行起写，避免 shiftRows。
     */
    public void writeInventoryEditExportSheet(Workbook workbook, String sheetName, String mc, String versionNo,
                                              Set<String> highlightHeaders, Set<String> excludeHeaders,
                                              List<Map<String, Object>> preloadedRows, int reservedTopRows)
            throws Exception {
        ReportData data = queryInventoryEditReport(mc, versionNo, false, preloadedRows);
        Sheet sheet = workbook.getSheet(sheetName);
        if (sheet == null) {
            throw new IllegalArgumentException("缺少 sheet: " + sheetName);
        }
        writeSheet(workbook, sheet, data, versionNo, PvaExportStyles.create(workbook),
                highlightHeaders, excludeHeaders, reservedTopRows);
    }

    /**
     * 库存导出「项目清单」参考 Sheet：全量；可编辑库存账号导出黄表头。
     */
    public void writeProjectListReferenceSheet(Workbook workbook, String sheetName, String versionNo)
            throws Exception {
        writeProjectListReferenceSheet(workbook, sheetName, versionNo, null, null);
    }

    public void writeProjectListReferenceSheet(Workbook workbook, String sheetName, String versionNo,
                                                 Set<String> highlightHeaders)
            throws Exception {
        writeProjectListReferenceSheet(workbook, sheetName, versionNo, null, highlightHeaders);
    }

    public void writeProjectListReferenceSheet(Workbook workbook, String sheetName, String versionNo,
                                                 String viewer, Set<String> highlightHeaders)
            throws Exception {
        writeProjectListReferenceSheet(workbook, sheetName, versionNo, viewer, highlightHeaders, false);
    }

    /**
     * @param allProjects true 时参考表带出全部项目清单，不按当前 MC/PC 过滤
     */
    public void writeProjectListReferenceSheet(Workbook workbook, String sheetName, String versionNo,
                                                 String viewer, Set<String> highlightHeaders,
                                                 boolean allProjects)
            throws Exception {
        Set<String> effectiveHighlight = highlightHeaders;
        if (viewer != null && !viewAllService.canEditInventoryData(viewer)) {
            effectiveHighlight = java.util.Collections.emptySet();
        }
        ReportData data = queryInternal("projectList", versionNo, true, viewer, allProjects);
        List<Map<String, Object>> rows = PvaProjectListService.distinctExportRows(data.rows);
        ReportData exportData = new ReportData(data.reportKey, data.label, data.columns, rows);
        Sheet sheet = workbook.getSheet(sheetName);
        if (sheet == null) {
            throw new IllegalArgumentException("缺少 sheet: " + sheetName);
        }
        writeSheet(workbook, sheet, exportData, versionNo, PvaExportStyles.create(workbook), effectiveHighlight,
                PvaProjectListService.exportExcludeHeaders());
    }

    private List<Map<String, Object>> preFilterInventoryByMc(List<Map<String, Object>> rows,
                                                               String restrictMc,
                                                               Set<String> projectKeys) {
        if (rows == null || rows.isEmpty() || restrictMc == null) {
            return rows;
        }
        Map<String, Map<String, String>> projectInfos = loadProjectInfos();
        List<Map<String, Object>> kept = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : rows) {
            if (rowAllowedByDbProject(row, restrictMc, projectKeys, projectInfos)) {
                kept.add(row);
            }
        }
        return kept;
    }

    private boolean rowAllowedByDbProject(Map<String, Object> row, String restrictMc,
                                          Set<String> projectKeys,
                                          Map<String, Map<String, String>> projectInfos) {
        String storedNo = stringValue(row.get("ProjectNo")).trim();
        String storedName = stringValue(row.get("ProjectName")).trim();
        if (isBlankOrNa(storedNo) && isBlankOrNa(storedName)) {
            // 库内仍为空：先放行给 enrich（上期/PR/MTR 可能配上本 MC 项目）；最终仍由 filterRowsByMc 收口。
            // 库内仍无项目：留给未匹配审核人（孙静/赵永晓）认领；普通 MC 在 filterRowsByMc 收口。
            return true;
        }
        Map<String, Object> probe = new LinkedHashMap<String, Object>();
        probe.put("ProjectNo", storedNo);
        probe.put("ProjectName", storedName);
        Map<String, String> info = projectInfo(projectInfos, firstNonEmpty(storedNo, storedName));
        probe.put("Mc", info.get("mc"));
        probe.put("MC", info.get("mc"));
        probe.put("Pc", info.get("pc"));
        probe.put("PC", info.get("pc"));
        return PvaMcScope.rowAllowed(probe, restrictMc, projectKeys);
    }

    private PvaWorkbookLogic.Facts loadFacts(String versionNo) {
        String key = versionNo == null ? "" : versionNo.trim();
        synchronized (factsByVersion) {
            PvaWorkbookLogic.Facts cached = factsByVersion.get(key);
            if (cached != null) {
                return cached;
            }
            List<Map<String, Object>> budgets = filterBudgetYear(
                    queryAllSafe("PVA_ProjectBudget", false, versionNo), versionNo);
            PvaWorkbookLogic.Facts facts = loadFactsUncached(versionNo, budgets);
            factsByVersion.put(key, facts);
            return facts;
        }
    }

    private PvaWorkbookLogic.Facts loadFactsUncached(String versionNo, List<Map<String, Object>> budgets) {
        Map<String, Map<String, String>> projectInfos = loadProjectInfos();
        List<Map<String, Object>> inventory = queryAll("PVA_RdInventory", true, versionNo);
        enrichDetailRows("inventory", inventory, versionNo, false);
        PvaReportObMerge.mergeQueryRows("inventory", inventory, projectInfos);
        List<Map<String, Object>> opo = queryAll("PVA_Opo", true, versionNo);
        enrichDetailRows("opo", opo, versionNo, false);
        PvaReportObMerge.mergeQueryRows("opo", opo, projectInfos);
        List<Map<String, Object>> wip = queryAll("PVA_Wip", true, versionNo);
        enrichDetailRows("wip", wip, versionNo, false);
        PvaReportObMerge.mergeQueryRows("wip", wip, projectInfos);
        List<Map<String, Object>> projects = queryAllSafe("PVA_ProjectList", false, versionNo);
        List<Map<String, Object>> consume = queryConsumeAggregated(versionNo);
        PvaReportObMerge.mergeQueryRows("rdConsume", consume, projectInfos, false);
        List<Map<String, Object>> workOrders = queryWorkOrdersSlim(versionNo);
        PvaReportObMerge.mergeQueryRows("workOrders", workOrders, projectInfos, false);
        if (budgets != null) {
            PvaReportObMerge.mergeQueryRows("projectBudget", budgets, projectInfos, false);
        }
        Map<String, String> partCategory = new HashMap<String, String>();
        Map<String, String> partGroupDesc = new HashMap<String, String>();
        for (Map<String, Object> row : inventory) {
            String part = stringValue(row.get("MaterialNo")).trim();
            if (part.isEmpty() || partCategory.containsKey(part)) {
                continue;
            }
            partCategory.put(part, stringValue(row.get("品类")));
            partGroupDesc.put(part, stringValue(row.get("物料组描述")));
        }
        for (Map<String, Object> row : opo) {
            String part = stringValue(row.get("MaterialNo")).trim();
            if (stringValue(row.get("品类")).isEmpty()) {
                row.put("品类", partCategory.get(part));
            }
            // 物料组描述仅来自 SAP 主数据 CategoryL3（品类三），不用库存/OPO 物料组字段
        }
        return new PvaWorkbookLogic.Facts(inventory, opo, wip, projects, consume, workOrders, budgets, versionNo);
    }

    private List<Map<String, Object>> filterBudgetYear(List<Map<String, Object>> rows, String versionNo) {
        if (rows == null || rows.isEmpty() || versionNo == null || versionNo.length() < 4) {
            return rows;
        }
        String year = versionNo.substring(0, 4);
        String shortYear = year.substring(2);
        List<Map<String, Object>> matched = new ArrayList<Map<String, Object>>();
        boolean anyYear = false;
        for (Map<String, Object> row : rows) {
        String value = stringValue(firstMapValue(row, "BudgetYear", "年份", "年"))
                    .replace(".0", "").replace("年", "").trim();
            if (!value.isEmpty()) {
                anyYear = true;
            }
            if (value.isEmpty() || year.equals(value) || shortYear.equals(value)) {
                matched.add(row);
            }
        }
        return anyYear ? matched : rows;
    }

    private List<Map<String, Object>> queryConsumeAggregated(String versionNo) {
        if (!tableExists("PVA_RdConsume")) {
            return new ArrayList<Map<String, Object>>();
        }
        String version = normalizeVersionNo(versionNo);
        if (version == null) {
            return new ArrayList<Map<String, Object>>();
        }
        String consumeVersion = latestVersionAtOrBefore("PVA_RdConsume", version);
        if (consumeVersion == null) {
            return new ArrayList<Map<String, Object>>();
        }
        if (!consumeVersion.equals(version)) {
            log.info("consume version {} empty, use {}", version, consumeVersion);
        }
        try {
            return jdbcTemplate.queryForList(
                    "SELECT LTRIM(RTRIM(ISNULL(MaintProjectName, N''))) AS MaintProjectName, "
                            + "LTRIM(RTRIM(ISNULL(MaintProjectNo, N''))) AS MaintProjectNo, "
                            + "LTRIM(RTRIM(ISNULL(PeriodMonth, N''))) AS PeriodMonth, "
                            + "LTRIM(RTRIM(ISNULL(SpecialAdj, N''))) AS SpecialAdj, "
                            + "LTRIM(RTRIM(ISNULL(WoYear2025, N''))) AS WoYear2025, "
                            + "LTRIM(RTRIM(ISNULL(FeeType3, N''))) AS FeeType3, "
                            + "LTRIM(RTRIM(ISNULL(FeeTypeDetail, N''))) AS FeeTypeDetail, "
                            + "LTRIM(RTRIM(ISNULL(FeeTypeInboundSplit, N''))) AS FeeTypeInboundSplit, "
                            + "SUM(ISNULL(ReportCnyAmt, 0)) AS ReportCnyAmt "
                            + "FROM dbo.PVA_RdConsume WITH (NOLOCK) "
                            + "WHERE LTRIM(RTRIM(CONVERT(varchar(20), VersionNo))) = ? "
                            + "GROUP BY LTRIM(RTRIM(ISNULL(MaintProjectName, N''))), "
                            + "LTRIM(RTRIM(ISNULL(MaintProjectNo, N''))), "
                            + "LTRIM(RTRIM(ISNULL(PeriodMonth, N''))), "
                            + "LTRIM(RTRIM(ISNULL(SpecialAdj, N''))), "
                            + "LTRIM(RTRIM(ISNULL(WoYear2025, N''))), "
                            + "LTRIM(RTRIM(ISNULL(FeeType3, N''))), "
                            + "LTRIM(RTRIM(ISNULL(FeeTypeDetail, N''))), "
                            + "LTRIM(RTRIM(ISNULL(FeeTypeInboundSplit, N'')))",
                    consumeVersion);
        } catch (Exception e) {
            log.warn("query consume aggregate failed: {}", e.getMessage());
            return new ArrayList<Map<String, Object>>();
        }
    }

    /** 当前快照没有该表时，用不超过该版本的最近一份（物耗按年累计上传，九月看八月的 1～7 月）。 */
    private String latestVersionAtOrBefore(String tableName, String versionNo) {
        try {
            String found = jdbcTemplate.queryForObject(
                    "SELECT MAX(LTRIM(RTRIM(CONVERT(varchar(20), VersionNo)))) "
                            + "FROM dbo." + tableName + " WITH (NOLOCK) "
                            + "WHERE LTRIM(RTRIM(CONVERT(varchar(20), VersionNo))) <= ?",
                    String.class, versionNo);
            if (found != null && !found.trim().isEmpty()) {
                return found.trim();
            }
        } catch (Exception e) {
            log.warn("latest version lookup {} failed: {}", tableName, e.getMessage());
        }
        return null;
    }

    private List<Map<String, Object>> queryWorkOrdersSlim(String versionNo) {
        if (!tableExists("PVA_RdWorkOrder")) {
            return new ArrayList<Map<String, Object>>();
        }
        String version = normalizeVersionNo(versionNo);
        if (version == null) {
            return new ArrayList<Map<String, Object>>();
        }
        try {
            return jdbcTemplate.queryForList(
                    "SELECT ProjectNo, MoveType, PostingDate, Amount, Currency "
                            + "FROM dbo.PVA_RdWorkOrder WITH (NOLOCK) "
                            + "WHERE LTRIM(RTRIM(CONVERT(varchar(20), VersionNo))) = ?",
                    version);
        } catch (Exception e) {
            log.warn("query work orders failed: {}", e.getMessage());
            return new ArrayList<Map<String, Object>>();
        }
    }

    private List<Map<String, Object>> queryAllSafe(String tableName, boolean versioned, String versionNo) {
        if (!tableExists(tableName)) {
            return new ArrayList<Map<String, Object>>();
        }
        try {
            return queryAll(tableName, versioned, versionNo);
        } catch (Exception e) {
            log.warn("query {} failed: {}", tableName, e.getMessage());
            return new ArrayList<Map<String, Object>>();
        }
    }

    private boolean tableExists(String tableName) {
        Integer n = jdbcTemplate.queryForObject(
                "SELECT CASE WHEN OBJECT_ID(N'dbo." + tableName + "', N'U') IS NULL THEN 0 ELSE 1 END",
                Integer.class);
        return n != null && n.intValue() == 1;
    }

    private List<Map<String, Object>> queryAll(String tableName, boolean versioned, String versionNo) {
        String sql = "SELECT * FROM dbo." + tableName;
        if (versioned) {
            String version = normalizeVersionNo(versionNo);
            if (version == null) {
                return new ArrayList<Map<String, Object>>();
            }
            sql += " WHERE LTRIM(RTRIM(CONVERT(varchar(20), VersionNo))) = ?";
            return jdbcTemplate.queryForList(sql, version);
        }
        return jdbcTemplate.queryForList(sql);
    }

    private static String normalizeVersionNo(String versionNo) {
        if (versionNo == null) {
            return null;
        }
        String version = versionNo.trim();
        return version.isEmpty() ? null : version;
    }

    private List<ReportBlock> pivotBlocks(String reportKey, String versionNo) {
        List<PivotBlockSpec> specs = new ArrayList<PivotBlockSpec>();
        if ("inventoryAnalysis".equals(reportKey)) {
            specs.add(block("库存价值", new String[]{"项目组"}, new String[]{"项目"}, "库存价值", "库存数量"));
            specs.add(block("料号分布", new String[]{"物料分类", "项目组"}, new String[]{"物料号"}, "库存价值", "库存数量"));
            specs.add(block("项目消耗", new String[]{"物料分类", "项目组", "处理建议"}, new String[]{"项目", "消耗规则"}, "库存价值", "库存数量"));
            specs.add(block("项目组消耗", new String[]{"物料分类", "处理建议"}, new String[]{"项目组", "消耗规则"}, "库存价值", "库存数量"));
            specs.add(block("品类分布", new String[]{"物料分类", "项目组", "处理建议"}, new String[]{"品类"}, "库存价值", "库存数量"));
            specs.add(block("项目组汇总", new String[0], new String[]{"项目组"}, "库存价值", "库存数量"));
            specs.add(block("项目号消耗", new String[]{"物料分类", "项目组", "处理建议"}, new String[]{"项目", "项目号"}, "库存价值", "库存数量"));
            specs.add(block("项目组规则", new String[]{"物料分类", "处理建议"}, new String[]{"项目组", "消耗规则"}, "库存价值", "库存数量"));
            specs.add(block("物料组品类", new String[]{"物料分类", "项目组", "处理建议"}, new String[]{"物料组描述", "品类"}, "库存价值", "库存数量"));
        } else if ("opoAnalysis".equals(reportKey)) {
            specs.add(block("价值对比", new String[]{"项目组"}, new String[]{"项目"}, "OPO价值", "未清数量"));
            specs.add(block("料号分布", new String[]{"项目组"}, new String[]{"物料号"}, "OPO价值", "未清数量"));
            specs.add(block("品类分布", new String[]{"项目组"}, new String[]{"品类"}, "OPO价值", "未清数量"));
            specs.add(block("项目组汇总", new String[0], new String[]{"项目组"}, "OPO价值", "未清数量"));
            specs.add(block("项目分类", new String[]{"物料分类"}, new String[]{"项目"}, "OPO价值", "未清数量"));
            specs.add(block("品类物料组", new String[]{"项目组"}, new String[]{"品类", "物料组描述"}, "OPO价值", "未清数量"));
        } else {
            specs.add(block("WIP价值", new String[]{"产品组", "工单归类", "项目组"}, new String[]{"项目名称"}, "WIP价值", "WIP数量"));
            specs.add(block("类型对比", new String[]{"项目组"}, new String[]{"项目名称", "工单类型"}, "WIP价值", "WIP数量"));
        }
        String base = pivotBaseSql(reportKey);
        List<ReportBlock> result = new ArrayList<ReportBlock>();
        for (PivotBlockSpec spec : specs) {
            StringBuilder select = new StringBuilder("SELECT ");
            List<String> outputFields = new ArrayList<String>();
            for (String field : spec.filters) {
                if (!outputFields.contains(field)) outputFields.add(field);
            }
            for (String field : spec.rows) {
                if (!outputFields.contains(field)) outputFields.add(field);
            }
            for (String field : outputFields) {
                select.append("b.[").append(field).append("] AS [").append(field).append("], ");
            }
            select.append("SUM(ISNULL(b.[value], 0)) AS [").append(spec.valueName).append("], ")
                    .append("SUM(ISNULL(b.[quantity], 0)) AS [").append(spec.quantityName).append("] ")
                    .append("FROM (").append(base).append(") b GROUP BY ");
            for (int i = 0; i < outputFields.size(); i++) {
                if (i > 0) select.append(", ");
                select.append("b.[").append(outputFields.get(i)).append("]");
            }
            select.append(" ORDER BY ");
            if (outputFields.isEmpty()) select.append("(SELECT 0)");
            else select.append("b.[").append(outputFields.get(0)).append("]");
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(select.toString(), versionNo);
            List<String> columns = new ArrayList<String>(outputFields);
            if (!columns.contains(spec.valueName)) {
                columns.add(spec.valueName);
            }
            if (!columns.contains(spec.quantityName)) {
                columns.add(spec.quantityName);
            }
            result.add(new ReportBlock(spec.name, spec.filters, columns,
                    spec.valueName, spec.quantityName, rows));
        }
        return result;
    }

    private PivotBlockSpec block(String name, String[] filters, String[] rows,
                                 String valueName, String quantityName) {
        return new PivotBlockSpec(name, Arrays.asList(filters), Arrays.asList(rows),
                valueName, quantityName);
    }

    private String pivotBaseSql(String reportKey) {
        if ("inventoryAnalysis".equals(reportKey)) {
            return "SELECT COALESCE(pl.ProjectNo, N'NA') AS [项目组], "
                    + "COALESCE(pl.Pdm2, N'NA') AS [PM], "
                    + "COALESCE(pr.ProjectName, N'NA') AS [项目], "
                    + "COALESCE(pr.ProjectName, N'NA') AS [项目号], "
                    + "i.MaterialNo AS [物料号], i.MaterialCategory AS [物料分类], "
                    + "i.CategoryL1 AS [品类], i.MaterialGroupDesc AS [物料组描述], "
                    + "CASE WHEN pr.ProjectName IS NULL THEN N'无法消耗' "
                    + "WHEN ISNULL(i.QtyOver541Days, 0) > 0 THEN N'缓慢消耗' ELSE N'正常消耗' END AS [处理建议], "
                    + "CASE WHEN pr.ProjectName IS NULL THEN N'无法消耗' "
                    + "WHEN ISNULL(i.QtyOver541Days, 0) > 0 THEN N'缓慢消耗' ELSE N'正常消耗' END AS [消耗规则], "
                    + "i.GroupTotalAmt AS [value], i.StockQty AS [quantity] "
                    + "FROM dbo.PVA_RdInventory i "
                    + "OUTER APPLY (SELECT TOP 1 ProjectName FROM dbo.PVA_Pr "
                    + "WHERE MaterialNo = i.MaterialNo AND ProjectName IS NOT NULL ORDER BY OrderTime DESC) pr "
                    + "OUTER APPLY (SELECT TOP 1 ProjectNo, Pdm2 FROM dbo.PVA_ProjectList "
                    + "WHERE ProjectCode = pr.ProjectName OR ProjectName = pr.ProjectName) pl "
                    + "WHERE i.VersionNo = ?";
        }
        if ("opoAnalysis".equals(reportKey)) {
            return "SELECT COALESCE(pl.ProjectNo, N'NA') AS [项目组], "
                    + "COALESCE(pr.ProjectName, N'NA') AS [项目], o.MaterialNo AS [物料号], "
                    + "o.Category AS [品类], o.MaterialGroup AS [物料组描述], "
                    + "CASE WHEN COALESCE(pr.ProjectName, N'NA') = N'400G OFC-EMLITFLN/Sipho' "
                    + "THEN N'PIC' ELSE N'原材料' END AS [物料分类], "
                    + "o.LocalCurrencyTotalAmt AS [value], o.OpenQty AS [quantity] "
                    + "FROM dbo.PVA_Opo o "
                    + "OUTER APPLY (SELECT TOP 1 ProjectName FROM dbo.PVA_Pr "
                    + "WHERE MaterialNo = o.MaterialNo AND ProjectName IS NOT NULL ORDER BY OrderTime DESC) pr "
                    + "OUTER APPLY (SELECT TOP 1 ProjectNo FROM dbo.PVA_ProjectList "
                    + "WHERE ProjectCode = pr.ProjectName OR ProjectName = pr.ProjectName) pl "
                    + "WHERE o.VersionNo = ?";
        }
        return "SELECT COALESCE(pl.ProjectNo, w.ProjectCode, N'NA') AS [产品组], "
                + "COALESCE(w.ProjectGroup, N'NA') AS [项目组], "
                + "w.ProjectName AS [项目名称], w.WoType AS [工单类型], "
                + "CASE WHEN NULLIF(LTRIM(RTRIM(w.WoType)), N'') IS NULL "
                + "THEN N'' ELSE N'正常WIP' END AS [工单归类], "
                + "w.WipTotalAmt AS [value], w.WipQty AS [quantity] "
                + "FROM dbo.PVA_Wip w "
                + WIP_PROJECT_APPLY
                + "WHERE w.VersionNo = ? "
                + "AND NULLIF(LTRIM(RTRIM(w.WoType)), N'') IS NOT NULL";
    }

    private void writeSheet(Workbook workbook, ReportData data, String versionNo, PvaExportStyles styles) {
        writeSheet(workbook, null, data, versionNo, styles);
    }

    public void writeExportOntoExistingSheet(Workbook workbook, String sheetName, String reportKey,
                                             String versionNo, String mc) throws Exception {
        writeExportOntoExistingSheet(workbook, sheetName, reportKey, versionNo, mc, null);
    }

    public void writeExportOntoExistingSheet(Workbook workbook, String sheetName, String reportKey,
                                             String versionNo, String mc,
                                             Set<String> highlightHeaders) throws Exception {
        writeExportOntoExistingSheet(workbook, sheetName, reportKey, versionNo, mc, highlightHeaders, null);
    }

    public void writeExportOntoExistingSheet(Workbook workbook, String sheetName, String reportKey,
                                             String versionNo, String mc,
                                             Set<String> highlightHeaders,
                                             Set<String> excludeHeaders) throws Exception {
        ReportData data = queryInternal(reportKey, versionNo, true, mc);
        Sheet sheet = workbook.getSheet(sheetName);
        if (sheet == null) {
            throw new IllegalArgumentException("缺少 sheet: " + sheetName);
        }
        writeSheet(workbook, sheet, data, versionNo, PvaExportStyles.create(workbook),
                highlightHeaders, excludeHeaders);
    }

    private void writeSheet(Workbook workbook, Sheet existingSheet, ReportData data, String versionNo,
                            PvaExportStyles styles) {
        writeSheet(workbook, existingSheet, data, versionNo, styles, null);
    }

    private void writeSheet(Workbook workbook, Sheet existingSheet, ReportData data, String versionNo,
                            PvaExportStyles styles, Set<String> highlightHeaders) {
        writeSheet(workbook, existingSheet, data, versionNo, styles, highlightHeaders, null);
    }

    private void writeSheet(Workbook workbook, Sheet existingSheet, ReportData data, String versionNo,
                            PvaExportStyles styles, Set<String> highlightHeaders,
                            Set<String> excludeHeaders) {
        writeSheet(workbook, existingSheet, data, versionNo, styles, highlightHeaders, excludeHeaders, 0);
    }

    private void writeSheet(Workbook workbook, Sheet existingSheet, ReportData data, String versionNo,
                            PvaExportStyles styles, Set<String> highlightHeaders,
                            Set<String> excludeHeaders, int reservedTopRows) {
        Sheet sheet = existingSheet;
        if (sheet == null) {
        String sheetName = data.label.length() > 31
                ? data.label.substring(0, 31) : data.label;
            sheet = workbook.createSheet(sheetName);
        } else if (reservedTopRows > 0) {
            clearSheetRowsFrom(sheet, reservedTopRows);
        } else {
            clearSheetRows(sheet);
        }
        sheet.setDefaultRowHeightInPoints(PvaExportStyles.DATA_HEIGHT);
        sheet.setDisplayGridlines(false);
        if (!data.blocks.isEmpty()) {
            int[] widths = new int[64];
            int rowOffset = 0;
            rowOffset = writeTitleRow(sheet, styles.sheetTitle, PvaExportStyles.SHEET_TITLE_HEIGHT,
                    data.label, maxBlockColumns(data.blocks), widths, rowOffset);
            sheet.setRowSumsBelow(false);
            boolean firstBlock = true;
            for (ReportBlock block : data.blocks) {
                rowOffset = writeBlock(sheet, block, rowOffset, styles, widths, !firstBlock);
                firstBlock = false;
            }
            applyColumnWidths(sheet, maxBlockColumns(data.blocks), widths);
            if (maxBlockColumns(data.blocks) > 0) {
                sheet.createFreezePane(0, 1);
            }
            return;
        }
        List<String> headers = new ArrayList<String>();
        List<String> valueKeys = new ArrayList<String>();
        for (String column : data.columns) {
            if (excludeHeaders != null && excludeHeaders.contains(column)) {
                continue;
            }
            addExportColumn(headers, valueKeys, column, column);
        }
        boolean outline = isOutlineReport(data.reportKey);
        boolean outlineIntegerAmounts = outline;
        List<ExportColGroup> colGroups = outline
                ? buildExportColGroups(data.reportKey, headers) : Collections.<ExportColGroup>emptyList();
        if (!colGroups.isEmpty()) {
            Map<String, String> keyByHeader = new LinkedHashMap<String, String>();
            for (int i = 0; i < headers.size(); i++) {
                keyByHeader.put(headers.get(i), valueKeys.get(i));
            }
            headers = new ArrayList<String>();
            valueKeys = new ArrayList<String>();
            for (ExportColGroup group : colGroups) {
                for (String column : group.columns) {
                    headers.add(column);
                    String key = keyByHeader.get(column);
                    valueKeys.add(key == null ? column : key);
                }
            }
        }
        int colCount = Math.max(1, headers.size());
        int[] widths = new int[Math.max(16, colCount)];
        int rowIdx = Math.max(0, reservedTopRows);
        int headerRowIndex;
        if (!colGroups.isEmpty()) {
            headerRowIndex = writeGroupedHeaders(sheet, colGroups, styles, widths);
            rowIdx = headerRowIndex + 1;
        } else {
            Row header = sheet.createRow(rowIdx++);
            header.setHeightInPoints(PvaExportStyles.HEADER_HEIGHT);
        for (int i = 0; i < headers.size(); i++) {
                Cell cell = header.createCell(i);
                cell.setCellValue(headers.get(i));
                boolean highlight = isHighlightColumn(highlightHeaders, headers.get(i));
                cell.setCellStyle(highlight ? styles.editableHeader
                        : styles.header(isChildHeader(headers.get(i))));
                noteWidth(widths, i, widthHintForHeader(headers.get(i)));
            }
            headerRowIndex = rowIdx - 1;
        }
        Set<String> parentIds = parentOutlineIds(data.rows);
        int[] lastDesc = outline ? lastDescendantIndexes(data.rows) : new int[0];
        int budgetCol = headerIndex(headers, "2026预算");
        if (budgetCol < 0) {
            budgetCol = headerIndex(headers, "物耗预算 Y26");
        }
        int consumeCol = headerIndex(headers, "物耗财务-合计");
        if (consumeCol < 0) {
            consumeCol = headerIndex(headers, "物耗-合计 1月~6月");
        }
        for (int r = 0; r < data.rows.size(); r++) {
            Row row = sheet.createRow(rowIdx++);
            row.setHeightInPoints(PvaExportStyles.DATA_HEIGHT);
            Map<String, Object> values = data.rows.get(r);
            boolean alt = r % 2 == 1;
            int band = styleBand(values, alt, parentIds);
            boolean summary = outline && lastDesc[r] > r;
            int excelRow = headerRowIndex + 2 + r;
            int firstChildExcel = excelRow + 1;
            int lastChildExcel = outline ? headerRowIndex + 2 + lastDesc[r] : excelRow;
            for (int c = 0; c < headers.size(); c++) {
                String valueColumn = valueKeys.get(c);
                boolean highlight = isHighlightColumn(highlightHeaders, headers.get(c));
                writeOutlineCell(row.createCell(c), values.get(valueColumn), styles, band, widths, c,
                        headers.get(c), valueColumn, outline, summary, excelRow,
                        firstChildExcel, lastChildExcel, headers, budgetCol, consumeCol, highlight,
                        outlineIntegerAmounts);
            }
        }
        if ("inventory".equals(data.reportKey)) {
            capInventoryNarrowColumns(headers, widths);
        }
        applyColumnWidths(sheet, colCount, widths);
        int freezeColSplit = 0;
        if ("inventory".equals(data.reportKey) && !headers.isEmpty()) {
            PvaInventoryExportColumnOutline.apply(sheet, headers);
            freezeColSplit = PvaInventoryExportColumnOutline.freezeColSplit(headers);
        } else if ("opo".equals(data.reportKey) && !headers.isEmpty()) {
            PvaOpoExportColumnOutline.apply(sheet, headers);
        }
        sheet.createFreezePane(freezeColSplit, headerRowIndex + 1);
        if (!headers.isEmpty() && !data.rows.isEmpty()) {
            sheet.setAutoFilter(new CellRangeAddress(headerRowIndex, headerRowIndex + data.rows.size(),
                    0, headers.size() - 1));
        }
        applyExcelOutline(sheet, data, headerRowIndex + 1);
    }

    private int writeBlock(Sheet sheet, ReportBlock block, int rowOffset,
                           PvaExportStyles styles, int[] widths, boolean collapse) {
        int colCount = Math.max(1, block.columns.size());
        int titleRow = rowOffset;
        rowOffset = writeTitleRow(sheet, styles.sectionTitle, PvaExportStyles.SECTION_TITLE_HEIGHT,
                block.name, colCount, widths, rowOffset);
        int contentStart = rowOffset;
        Row header = sheet.createRow(rowOffset++);
        header.setHeightInPoints(PvaExportStyles.HEADER_HEIGHT);
        for (int i = 0; i < block.columns.size(); i++) {
            Cell cell = header.createCell(i);
            cell.setCellValue(block.columns.get(i));
            cell.setCellStyle(styles.header(false));
            noteWidth(widths, i, widthHintForHeader(block.columns.get(i)));
        }
        int r = 0;
        for (Map<String, Object> values : block.rows) {
            Row row = sheet.createRow(rowOffset++);
            row.setHeightInPoints(PvaExportStyles.DATA_HEIGHT);
            boolean alt = r++ % 2 == 1;
            int band = styleBand(values, alt, Collections.<String>emptySet());
            for (int i = 0; i < block.columns.size(); i++) {
                writeTypedCell(row.createCell(i), values.get(block.columns.get(i)),
                        styles, band, widths, i, block.columns.get(i), block.columns.get(i));
            }
        }
        int contentEnd = rowOffset - 1;
        if (contentEnd > contentStart && contentEnd - titleRow < 900) {
            sheet.groupRow(contentStart, contentEnd);
            if (collapse) {
                sheet.setRowGroupCollapsed(contentStart, true);
            }
        }
        return rowOffset + 1;
    }

    private int writeTitleRow(Sheet sheet, CellStyle style, float height, String text,
                              int colCount, int[] widths, int rowOffset) {
        Row title = sheet.createRow(rowOffset);
        title.setHeightInPoints(height);
        Cell cell = title.createCell(0);
        cell.setCellValue(text);
        cell.setCellStyle(style);
        noteWidth(widths, 0, text);
        for (int i = 1; i < colCount; i++) {
            Cell rest = title.createCell(i);
            rest.setCellStyle(style);
        }
        if (colCount > 1) {
            sheet.addMergedRegion(new CellRangeAddress(rowOffset, rowOffset, 0, colCount - 1));
        }
        return rowOffset + 1;
    }

    private void applyExcelOutline(Sheet sheet, ReportData data, int firstDataRow) {
        applyRowOutline(sheet, data, firstDataRow);
    }

    private int writeGroupedHeaders(Sheet sheet, List<ExportColGroup> groups,
                                    PvaExportStyles styles, int[] widths) {
        sheet.setRowSumsRight(false);
        ensureColumnSummaryLeft(sheet);
        Row groupRow = sheet.createRow(0);
        Row leafRow = sheet.createRow(1);
        groupRow.setHeightInPoints(PvaExportStyles.HEADER_HEIGHT);
        leafRow.setHeightInPoints(PvaExportStyles.HEADER_HEIGHT);
        int col = 0;
        List<int[]> collapseGroups = new ArrayList<int[]>();
        List<String> flatHeaders = new ArrayList<String>();
        for (ExportColGroup group : groups) {
            int start = col;
            if (!group.grouped || group.columns.size() == 1) {
                String label = group.label;
                Cell top = groupRow.createCell(col);
                top.setCellValue(label);
                top.setCellStyle(styles.header(false));
                Cell bottom = leafRow.createCell(col);
                bottom.setCellValue(label);
                bottom.setCellStyle(styles.header(false));
                noteWidth(widths, col, widthHintForHeader(label));
                sheet.addMergedRegion(new CellRangeAddress(0, 1, col, col));
                flatHeaders.add(label);
                col++;
                continue;
            }
            for (int i = 0; i < group.columns.size(); i++) {
                String name = group.columns.get(i);
                Cell top = groupRow.createCell(col);
                if (i == 0) {
                    top.setCellValue(group.label);
                }
                top.setCellStyle(styles.header(false));
                Cell bottom = leafRow.createCell(col);
                bottom.setCellValue(name);
                boolean child = i > 0 && !isParentHeader(name);
                bottom.setCellStyle(styles.header(child));
                noteWidth(widths, col, widthHintForHeader(name));
                flatHeaders.add(name);
                col++;
            }
            int end = col - 1;
            if (end > start) {
                sheet.addMergedRegion(new CellRangeAddress(0, 0, start, end));
                sheet.groupColumn(start + 1, end);
                if (group.collapsed) {
                    collapseGroups.add(new int[]{start + 1, end});
                }
            }
        }
        // 与页面一致：库存分类 / 消耗规则 / 费用类明细默认折叠
        applyNestedAnalysisColOutlines(sheet, flatHeaders, collapseGroups);
        for (int[] range : collapseGroups) {
            sheet.setColumnGroupCollapsed(range[0], true);
        }
        return 1;
    }

    /** 汇总列在左：母列可见，右侧明细可折叠（对齐页面 stub）。 */
    private static void ensureColumnSummaryLeft(Sheet sheet) {
        org.apache.poi.xssf.usermodel.XSSFSheet xssf = unwrapXssfSheet(sheet);
        if (xssf == null) {
            return;
        }
        org.openxmlformats.schemas.spreadsheetml.x2006.main.CTWorksheet ct = xssf.getCTWorksheet();
        org.openxmlformats.schemas.spreadsheetml.x2006.main.CTSheetPr pr =
                ct.isSetSheetPr() ? ct.getSheetPr() : ct.addNewSheetPr();
        org.openxmlformats.schemas.spreadsheetml.x2006.main.CTOutlinePr outline =
                pr.isSetOutlinePr() ? pr.getOutlinePr() : pr.addNewOutlinePr();
        outline.setSummaryBelow(false);
        outline.setSummaryRight(false);
    }

    private static org.apache.poi.xssf.usermodel.XSSFSheet unwrapXssfSheet(Sheet sheet) {
        if (sheet instanceof org.apache.poi.xssf.usermodel.XSSFSheet) {
            return (org.apache.poi.xssf.usermodel.XSSFSheet) sheet;
        }
        Workbook wb = sheet.getWorkbook();
        if (wb instanceof SXSSFWorkbook) {
            return ((SXSSFWorkbook) wb).getXSSFWorkbook().getSheet(sheet.getSheetName());
        }
        return null;
    }

    /**
     * 页面嵌套列分组：库存总价值→原/半/成；库存正常消耗→无法/缓慢；费用类-合计→费用明细。
     * 外层价值/物耗内部展开时，这些明细仍默认折叠。
     */
    private static void applyNestedAnalysisColOutlines(Sheet sheet, List<String> headers,
                                                       List<int[]> collapseGroups) {
        addNestedColCollapse(sheet, headers, collapseGroups, "库存总价值", STOCK_TOTAL_CHILDREN);
        addNestedColCollapse(sheet, headers, collapseGroups, "库存 正常消耗", CONSUME_OUTLINE_CHILDREN);
        addNestedColCollapse(sheet, headers, collapseGroups, "费用类-合计", FEE_TOTAL_CHILDREN);
    }

    private static void addNestedColCollapse(Sheet sheet, List<String> headers,
                                             List<int[]> collapseGroups,
                                             String parent, List<String> children) {
        int parentIdx = headerIndex(headers, parent);
        if (parentIdx < 0 || children == null || children.isEmpty()) {
            return;
        }
        Set<String> childSet = new HashSet<String>(children);
        int from = parentIdx + 1;
        if (from >= headers.size() || !childSet.contains(headers.get(from))) {
            return;
        }
        int to = from;
        while (to + 1 < headers.size() && childSet.contains(headers.get(to + 1))) {
            to++;
        }
        sheet.groupColumn(from, to);
        collapseGroups.add(new int[]{from, to});
    }

    private static boolean isOutlineReport(String reportKey) {
        return "analysisSummary".equals(reportKey) || "classificationSummary".equals(reportKey);
    }

    private static List<ExportColGroup> buildExportColGroups(String reportKey, List<String> headers) {
        Set<String> present = new HashSet<String>(headers);
        List<ColGroupDef> defs = new ArrayList<ColGroupDef>();
        if ("analysisSummary".equals(reportKey) || "classificationSummary".equals(reportKey)) {
            defs.add(new ColGroupDef("物耗财务-合计",
                    monthHeaders(headers), true));
            defs.add(new ColGroupDef("物耗内部-合计", ISSUE_TOTAL_CHILDREN, true));
            defs.add(new ColGroupDef("价值合计 （库存+OPO+WIP）",
                    valueOutlineChildren(), false));
        } else {
            defs.add(new ColGroupDef("价值合计 （库存+OPO+WIP）",
                    valueOutlineChildren(), false));
            defs.add(new ColGroupDef("物耗-合计 1月~6月", monthHeaders(headers), true));
            defs.add(new ColGroupDef("专项类-合计", SPECIAL_TOTAL_CHILDREN, true));
        }
        Map<String, ColGroupDef> parentToGroup = new HashMap<String, ColGroupDef>();
        Map<String, ColGroupDef> childToGroup = new HashMap<String, ColGroupDef>();
        for (ColGroupDef def : defs) {
            List<String> kids = pickPresent(def.children, present);
            kids.remove(def.parent);
            if (!present.contains(def.parent) || kids.isEmpty()) {
                continue;
            }
            ColGroupDef live = new ColGroupDef(def.parent, kids, def.collapsed);
            parentToGroup.put(live.parent, live);
            for (String child : live.children) {
                childToGroup.put(child, live);
            }
        }
        Set<String> seen = new HashSet<String>();
        List<ExportColGroup> result = new ArrayList<ExportColGroup>();
        for (String header : headers) {
            if (seen.contains(header)) {
                continue;
            }
            ColGroupDef asParent = parentToGroup.get(header);
            if (asParent != null) {
                List<String> cols = new ArrayList<String>();
                cols.add(asParent.parent);
                cols.addAll(asParent.children);
                for (String col : cols) {
                    seen.add(col);
                }
                result.add(new ExportColGroup(asParent.parent, true, asParent.collapsed, cols));
                continue;
            }
            ColGroupDef asChild = childToGroup.get(header);
            if (asChild != null) {
                seen.add(header);
                continue;
            }
            seen.add(header);
            result.add(new ExportColGroup(header, false, false, Collections.singletonList(header)));
        }
        return result;
    }

    private static List<String> monthHeaders(List<String> headers) {
        List<String> months = new ArrayList<String>();
        for (String header : headers) {
            if (isMonthHeader(header)) {
                months.add(header);
            }
        }
        return months;
    }

    private static List<String> pickPresent(List<String> names, Set<String> present) {
        List<String> result = new ArrayList<String>();
        for (String name : names) {
            if (present.contains(name)) {
                result.add(name);
            }
        }
        return result;
    }

    private static List<String> concat(List<String> a, List<String> b) {
        List<String> result = new ArrayList<String>(a);
        result.addAll(b);
        return result;
    }

    private static List<String> concat(List<String> a, List<String> b, List<String> c) {
        List<String> result = concat(a, b);
        result.addAll(c);
        return result;
    }

    /** 与页面展开态列序一致：库存总价值下挂原/半/成，正常消耗下挂无法/缓慢。 */
    private static List<String> valueOutlineChildren() {
        List<String> cols = new ArrayList<String>();
        cols.add("库存总价值");
        cols.addAll(STOCK_TOTAL_CHILDREN);
        cols.add("WIP价值");
        cols.add("OPO价值");
        cols.add("库存 正常消耗");
        cols.addAll(CONSUME_OUTLINE_CHILDREN);
        return cols;
    }

    private static List<String> list(String... names) {
        return new ArrayList<String>(Arrays.asList(names));
    }

    private void applyRowOutline(Sheet sheet, ReportData data, int firstDataRow) {
        List<Map<String, Object>> rows = data.rows;
        if (rows == null || rows.isEmpty() || rows.size() >= 5000) {
            return;
        }
        boolean hasOutline = false;
        for (Map<String, Object> row : rows) {
            if (!outlineId(row.get("_id")).isEmpty()) {
                hasOutline = true;
                break;
            }
        }
        if (!hasOutline) {
            return;
        }
        sheet.setRowSumsBelow(false);
        List<int[]> groups = new ArrayList<int[]>();
        for (int i = 0; i < rows.size(); i++) {
            String id = outlineId(rows.get(i).get("_id"));
            if (id.isEmpty()) {
                continue;
            }
            int last = lastDescendantIndex(rows, i, id);
            if (last <= i) {
                continue;
            }
            groups.add(new int[]{firstDataRow + i + 1, firstDataRow + last, analysisCollapse(data, id) ? 1 : 0});
        }
        for (int[] group : groups) {
            sheet.groupRow(group[0], group[1]);
        }
        for (int[] group : groups) {
            if (group[2] == 1) {
                sheet.setRowGroupCollapsed(group[0], true);
            }
        }
    }

    private static boolean analysisCollapse(ReportData data, String id) {
        return ("analysisSummary".equals(data.reportKey) || "classificationSummary".equals(data.reportKey))
                && !"non-coherent".equals(id);
    }

    private static int lastDescendantIndex(List<Map<String, Object>> rows, int parentIndex, String parentId) {
        int last = parentIndex;
        for (int j = parentIndex + 1; j < rows.size(); j++) {
            if (!isUnderParent(rows, j, parentId)) {
                break;
            }
            last = j;
        }
        return last;
    }

    private static boolean isUnderParent(List<Map<String, Object>> rows, int index, String parentId) {
        String current = outlineId(rows.get(index).get("_parent"));
        int guard = 0;
        while (!current.isEmpty() && guard++ < 8) {
            if (parentId.equals(current)) {
                return true;
            }
            current = parentOf(rows, current);
        }
        return false;
    }

    private static String parentOf(List<Map<String, Object>> rows, String id) {
        for (Map<String, Object> row : rows) {
            if (id.equals(outlineId(row.get("_id")))) {
                return outlineId(row.get("_parent"));
            }
        }
        return "";
    }

    private static String outlineId(Object value) {
        if (value == null) {
            return "";
        }
        String text = String.valueOf(value).trim();
        return "null".equalsIgnoreCase(text) ? "" : text;
    }

    private static boolean isMonthHeader(String header) {
        return header != null && header.matches("物耗-\\d+月.*") && !header.contains("合计");
    }

    private static String widthHintForHeader(String header) {
        if (header == null || header.isEmpty()) {
            return "";
        }
        if (isMonthHeader(header)
                || "物耗财务-合计".equals(header)
                || header.contains("物耗-合计")) {
            return "000,000,000.00";
        }
        if ("产品组".equals(header)) {
            return "1.6T/0.8T";
        }
        if ("转产状态".equals(header)) {
            return "转产状态";
        }
        if ("项目清单".equals(header) || "项目2-合并".equals(header)
                || "项目名称".equals(header) || "项目".equals(header)) {
            return "0000000000000000000000";
        }
        if ("项目号".equals(header)) {
            return "500491-2";
        }
        if ("MC".equals(header) || "PM".equals(header)) {
            return "王萍";
        }
        if ("PDM".equals(header)) {
            return "郭金明";
        }
        if ("预算使用率".equals(header)) {
            return "000%";
        }
        if ("2026预算".equals(header) || "物耗预算 Y26".equals(header)) {
            return "000,000,000.00";
        }
        return header;
    }

    private static boolean isHighlightColumn(Set<String> highlightHeaders, String header) {
        return highlightHeaders != null && !highlightHeaders.isEmpty() && highlightHeaders.contains(header);
    }

    private void writeOutlineCell(Cell cell, Object value, PvaExportStyles styles,
                                  int band, int[] widths, int col,
                                  String header, String dbColumn,
                                  boolean outline, boolean summary, int excelRow,
                                  int firstChildExcel, int lastChildExcel,
                                  List<String> headers, int budgetCol, int consumeCol,
                                  boolean highlight, boolean outlineIntegerAmounts) {
        if (outline && isPercentColumn(header, dbColumn) && budgetCol >= 0 && consumeCol >= 0) {
            String budgetRef = excelColumn(budgetCol) + excelRow;
            String consumeRef = excelColumn(consumeCol) + excelRow;
            cell.setCellFormula("IF(" + budgetRef + "=0,\"\"," + consumeRef + "/" + budgetRef + ")");
            cell.setCellStyle(styles.percent(band));
            noteWidth(widths, col, "000%");
            return;
        }
        if (summary && !isOutlineTextColumn(header) && !isPercentColumn(header, dbColumn)
                && lastChildExcel >= firstChildExcel) {
            String letter = excelColumn(col);
            // SUBTOTAL 会忽略子范围内已经是 SUBTOTAL 的中间汇总行，避免重复累计。
            cell.setCellFormula("SUBTOTAL(9," + letter + firstChildExcel + ":" + letter + lastChildExcel + ")");
            Number number = toNumber(value);
            cell.setCellStyle(amountExportStyle(styles, band, false, number, outlineIntegerAmounts));
            noteWidth(widths, col, number == null ? amountWidthHint(outlineIntegerAmounts)
                    : formatAmountHint(number, outlineIntegerAmounts));
            return;
        }
        if (outline && !summary) {
            String formula = leafTotalFormula(header, headers, excelRow);
            if (formula != null) {
                cell.setCellFormula(formula);
                Number number = toNumber(value);
                cell.setCellStyle(amountExportStyle(styles, band, false, number, outlineIntegerAmounts));
                noteWidth(widths, col, number == null ? amountWidthHint(outlineIntegerAmounts)
                        : formatAmountHint(number, outlineIntegerAmounts));
                return;
            }
        }
        writeTypedCell(cell, value, styles, band, widths, col, header, dbColumn, highlight, outlineIntegerAmounts);
    }

    private void writeTypedCell(Cell cell, Object value, PvaExportStyles styles,
                                int band, int[] widths, int col,
                                String header, String dbColumn) {
        writeTypedCell(cell, value, styles, band, widths, col, header, dbColumn, false, false);
    }

    private static String leafTotalFormula(String header, List<String> headers, int excelRow) {
        if ("库存总价值".equals(header)) {
            return joinPlus(headers, STOCK_TOTAL_CHILDREN, excelRow);
        }
        if ("价值合计 （库存+OPO+WIP）".equals(header)) {
            return joinPlus(headers, Arrays.asList("库存总价值", "WIP价值", "OPO价值"), excelRow);
        }
        if ("物耗财务-合计".equals(header) || "物耗-合计 1月~6月".equals(header)) {
            return joinPlus(headers, monthHeaders(headers), excelRow);
        }
        if ("费用类-合计".equals(header)) {
            return sumContiguous(headers, FEE_TOTAL_CHILDREN, excelRow);
        }
        if ("生产类-暂估损失".equals(header)) {
            int src = headerIndex(headers, "生产类-发料值");
            return src < 0 ? null : excelColumn(src) + excelRow + "*25%";
        }
        if ("账面值 生产类-待入库".equals(header)) {
            int src = headerIndex(headers, "生产类-待入库");
            return src < 0 ? null : excelColumn(src) + excelRow;
        }
        if ("生产类-发料值".equals(header)) {
            return joinPlus(headers, Arrays.asList("生产类-发料", "SAP工单-发料"), excelRow);
        }
        if ("实验类-发料值".equals(header)) {
            int src = headerIndex(headers, "实验类-发料");
            return src < 0 ? null : excelColumn(src) + excelRow;
        }
        if ("物耗内部-合计".equals(header)) {
            return joinPlus(headers, Arrays.asList("费用类-合计", "生产类-暂估损失"), excelRow);
        }
        if ("专项类-合计".equals(header)) {
            return joinPlus(headers, SPECIAL_TOTAL_CHILDREN, excelRow);
        }
        if ("TLL".equals(header) || "较验2-TLL".equals(header)) {
            int consume = headerIndex(headers, "物耗财务-合计");
            if (consume < 0) {
                consume = headerIndex(headers, "物耗-合计 1月~6月");
            }
            return consume < 0 ? null : excelColumn(consume) + excelRow;
        }
        if ("实验类-调整".equals(header)) {
            int src = headerIndex(headers, "实验类（实验工单/快速验证/超快验证/一次性辅助料）");
            return src < 0 ? null : excelColumn(src) + excelRow;
        }
        if ("生产损耗".equals(header)) {
            int consume = headerIndex(headers, "物耗财务-合计");
            if (consume < 0) {
                consume = headerIndex(headers, "物耗-合计 1月~6月");
            }
            int experiment = headerIndex(headers, "实验类（实验工单/快速验证/超快验证/一次性辅助料）");
            int special = headerIndex(headers, "专项类-合计");
            if (consume < 0 || experiment < 0 || special < 0) {
                return null;
            }
            return excelColumn(consume) + excelRow
                    + "-" + excelColumn(experiment) + excelRow
                    + "-" + excelColumn(special) + excelRow;
        }
        return null;
    }

    private static String joinPlus(List<String> headers, List<String> names, int excelRow) {
        List<String> refs = new ArrayList<String>();
        for (String name : names) {
            int idx = headerIndex(headers, name);
            if (idx >= 0) {
                refs.add(excelColumn(idx) + excelRow);
            }
        }
        if (refs.isEmpty()) {
            return null;
        }
        StringBuilder formula = new StringBuilder();
        for (int i = 0; i < refs.size(); i++) {
            if (i > 0) {
                formula.append('+');
            }
            formula.append(refs.get(i));
        }
        return formula.toString();
    }

    private static String sumContiguous(List<String> headers, List<String> names, int excelRow) {
        int min = Integer.MAX_VALUE;
        int max = -1;
        int found = 0;
        for (String name : names) {
            int idx = headerIndex(headers, name);
            if (idx >= 0) {
                found++;
                if (idx < min) {
                    min = idx;
                }
                if (idx > max) {
                    max = idx;
                }
            }
        }
        if (found == 0) {
            return null;
        }
        if (found == names.size() && max - min + 1 == found) {
            return "SUM(" + excelColumn(min) + excelRow + ":" + excelColumn(max) + excelRow + ")";
        }
        return joinPlus(headers, names, excelRow);
    }

    private static String joinMinus(List<String> headers, String left, String right, int excelRow) {
        int a = headerIndex(headers, left);
        int b = headerIndex(headers, right);
        if (a < 0 || b < 0) {
            return null;
        }
        return excelColumn(a) + excelRow + "-" + excelColumn(b) + excelRow;
    }

    private static int[] lastDescendantIndexes(List<Map<String, Object>> rows) {
        int[] last = new int[rows.size()];
        for (int i = 0; i < rows.size(); i++) {
            String id = outlineId(rows.get(i).get("_id"));
            last[i] = id.isEmpty() ? i : lastDescendantIndex(rows, i, id);
        }
        return last;
    }

    private static boolean isOutlineTextColumn(String header) {
        if (header == null || header.isEmpty()) {
            return true;
        }
        if (header.contains("说明") || header.contains("备注")) {
            return true;
        }
        return "项目2-合并".equals(header)
                || "项目清单".equals(header)
                || "产品组".equals(header)
                || "转产状态".equals(header)
                || "项目号".equals(header)
                || "MC".equals(header)
                || "PM".equals(header)
                || "PDM".equals(header);
    }

    private static int headerIndex(List<String> headers, String name) {
        if (headers == null || name == null) {
            return -1;
        }
        for (int i = 0; i < headers.size(); i++) {
            if (name.equals(headers.get(i))) {
                return i;
            }
        }
        return -1;
    }

    private static String excelColumn(int index) {
        StringBuilder text = new StringBuilder();
        int n = index + 1;
        while (n > 0) {
            int rem = (n - 1) % 26;
            text.insert(0, (char) ('A' + rem));
            n = (n - 1) / 26;
        }
        return text.toString();
    }

    private void writeTypedCell(Cell cell, Object value, PvaExportStyles styles,
                                int band, int[] widths, int col,
                                String header, String dbColumn, boolean highlight,
                                boolean outlineIntegerAmounts) {
        if (value == null) {
            cell.setBlank();
            cell.setCellStyle(highlight ? styles.editableText : styles.text(band));
            return;
        }
        if (value instanceof Timestamp || value instanceof java.sql.Date
                || value instanceof java.util.Date
                || value instanceof LocalDate || value instanceof java.time.LocalDateTime) {
            java.util.Date excelDate = com.pva.excel.PvaExportDates.toExcelDate(value);
            if (excelDate != null) {
                cell.setCellValue(excelDate);
                cell.setCellStyle(styles.date(band));
                noteWidth(widths, col, com.pva.excel.PvaExportDates.formatDisplay(value));
                return;
            }
        }
        if (isPercentColumn(header, dbColumn)) {
            Number number = toNumber(value);
            if (number != null && number.doubleValue() == 0d) {
                cell.setBlank();
                cell.setCellStyle(highlight ? styles.editableText : styles.text(band));
                return;
            }
            if (number != null) {
                cell.setCellValue(number.doubleValue());
                cell.setCellStyle(styles.percent(band));
                noteWidth(widths, col, "000%");
                return;
            }
        }
        boolean treatAsAmount = isAmountOrQtyColumn(header, dbColumn)
                || (outlineIntegerAmounts && !isOutlineTextColumn(header));
        if (treatAsAmount) {
            Number number = toNumber(value);
            if (number != null && number.doubleValue() == 0d && !exportKeepZero(header, dbColumn)) {
                cell.setBlank();
                cell.setCellStyle(highlight ? styles.editableText : styles.text(band));
                return;
            }
            if (number != null) {
                // 分析/分类汇总：单元格保留原值，仅用 #,##0 格式显示为整数（等同 Excel「减少小数位数」）
                cell.setCellValue(number.doubleValue());
                cell.setCellStyle(amountExportStyle(styles, band, highlight, number, outlineIntegerAmounts));
                noteWidth(widths, col, formatAmountHint(number, outlineIntegerAmounts));
                return;
            }
        }
        String text = toPlainText(value);
        cell.setCellValue(text);
        cell.setCellStyle(highlight ? styles.editableText : styles.text(band));
        if (!skipContentWidth(header) && !isInventoryNarrowColumn(header)) {
            noteWidth(widths, col, text);
        }
    }

    private static boolean skipContentWidth(String header) {
        return "项目清单".equals(header)
                || "项目2-合并".equals(header)
                || "项目名称".equals(header)
                || "项目".equals(header)
                || "产品组".equals(header)
                || "转产状态".equals(header)
                || "MC".equals(header)
                || "PM".equals(header)
                || "PDM".equals(header);
    }

    private static boolean isPercentColumn(String header, String dbColumn) {
        String key = ((header == null ? "" : header) + " " + (dbColumn == null ? "" : dbColumn));
        return key.contains("使用率");
    }

    private static boolean isAmountOrQtyColumn(String header, String dbColumn) {
        String key = ((header == null ? "" : header) + " " + (dbColumn == null ? "" : dbColumn));
        if (key.contains("使用率")) {
            return false;
        }
        if (key.matches(".*?(工厂|序号|代码|编号|单号|物料号|料号).*")
                && !key.matches(".*?(金额|数量|价值|总额).*")) {
            return false;
        }
        if ("净价".equals(header) || "NetPrice".equalsIgnoreCase(dbColumn)
                || "USD汇率".equals(header) || "UsdRate".equalsIgnoreCase(dbColumn)) {
            return true;
        }
        if (isInventoryAgingNumericHeader(header)) {
            return true;
        }
        if (dbColumn != null && dbColumn.matches("(?i).*(Qty\\d|QtyOver|QtyWithin|StockQty|OpenQty|WipQty|Amt\\w+).*")) {
            return true;
        }
        return key.matches("(?i).*(金额|数量|价值|总额|本位币|未清|单价|成本|预算|物耗|损耗|发料|领料|报废|待入库|原材料|半成品|成品|总计|消耗|生产交付类|实验类|TLL|Amt|Qty|Cost).*");
    }

    private static boolean exportKeepZero(String header, String dbColumn) {
        if ("实际输出数量".equals(header) || "ActualOutputQty".equalsIgnoreCase(dbColumn)) {
            return true;
        }
        if ("计划的输出数量".equals(header) || "PlannedOutputQty".equalsIgnoreCase(dbColumn)) {
            return true;
        }
        return false;
    }

    /** 库存账龄数量/金额桶（30天内、31-60天、30天内金额 等），工厂/物料号等仍走文本。 */
    private static boolean isInventoryAgingNumericHeader(String header) {
        if (header == null || header.isEmpty()) {
            return false;
        }
        if ("单价".equals(header) || "<1年金额".equals(header) || ">1年金额".equals(header)) {
            return true;
        }
        if (header.endsWith("天金额") || header.endsWith("天内金额")) {
            return true;
        }
        return header.matches("\\d+天内")
                || header.matches("\\d+-\\d+天")
                || header.matches("\\d+-\\d+天内")
                || "541天以上".equals(header);
    }

    private static boolean isChildHeader(String header) {
        if (header == null || header.isEmpty()) {
            return false;
        }
        if (isParentHeader(header)) {
            return false;
        }
        return isMonthHeader(header)
                || "生产交付类（EO/CR/CO/RO）".equals(header)
                || "原材料库存价值".equals(header)
                || "半成品库存价值".equals(header)
                || "成品库存价值".equals(header)
                || "库存 无法消耗".equals(header)
                || "库存 缓慢消耗".equals(header)
                || "WIP价值".equals(header)
                || "OPO价值".equals(header)
                || "实验类（实验工单/快速验证/超快验证/一次性辅助料）".equals(header)
                || "DPA/PVT领料".equals(header)
                || "ECX 报废".equals(header)
                || "MFG charge".equals(header)
                || "WaferQual".equals(header)
                || "分/盘/开/搭/取/样品/外/外".equals(header)
                || "辅耗材".equals(header)
                || "胶水".equals(header)
                || "二供领料（器件中心二供）".equals(header)
                || "暂估待产出".equals(header)
                || "账面值 生产类-待入库".equals(header)
                || "生产类-发料值".equals(header)
                || "实验类-发料值".equals(header)
                || "生产类-暂估损失".equals(header)
                || "24年12月末研发产出暂估差异".equals(header)
                || "生产类-待入库".equals(header)
                || "生产类-发料".equals(header)
                || "SAP工单-发料".equals(header)
                || "实验类-发料".equals(header)
                || "25年12月末研发产出暂估差异".equals(header);
    }

    private static boolean isParentHeader(String header) {
        return "价值合计 （库存+OPO+WIP）".equals(header)
                || "库存总价值".equals(header)
                || "库存 正常消耗".equals(header)
                || "物耗财务-合计".equals(header)
                || "物耗-合计 1月~6月".equals(header)
                || "费用类-合计".equals(header)
                || "物耗内部-合计".equals(header)
                || "专项类-合计".equals(header);
    }

    private static Set<String> parentOutlineIds(List<Map<String, Object>> rows) {
        Set<String> ids = new HashSet<String>();
        if (rows == null) {
            return ids;
        }
        for (Map<String, Object> row : rows) {
            String parent = outlineId(row.get("_parent"));
            if (!parent.isEmpty()) {
                ids.add(parent);
            }
        }
        return ids;
    }

    private static int styleBand(Map<String, Object> values, boolean alt, Set<String> parentIds) {
        int level = 0;
        if (values != null) {
            Object raw = values.get("_level");
            if (raw instanceof Number) {
                level = ((Number) raw).intValue();
            }
        }
        String id = values == null ? "" : outlineId(values.get("_id"));
        if (level == 1) {
            return PvaExportStyles.BAND_LEVEL1;
        }
        if (level == 2 && parentIds.contains(id)) {
            return PvaExportStyles.BAND_LEVEL2;
        }
        return alt ? PvaExportStyles.BAND_ALT : PvaExportStyles.BAND_WHITE;
    }

    private static Number toNumber(Object value) {
        if (value instanceof Number) {
            return (Number) value;
        }
        String text = String.valueOf(value).trim().replace(",", "");
        if (text.isEmpty() || !PLAIN_NUMBER.matcher(text).matches()) {
            return null;
        }
        try {
            return new BigDecimal(text);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    private static String toPlainText(Object value) {
        if (value instanceof BigDecimal) {
            return ((BigDecimal) value).stripTrailingZeros().toPlainString();
        }
        if (value instanceof Number) {
            Number number = (Number) value;
            if (number instanceof Double || number instanceof Float) {
                return BigDecimal.valueOf(number.doubleValue()).stripTrailingZeros().toPlainString();
            }
            return String.valueOf(number);
        }
        String text = String.valueOf(value).trim();
        String dateOnly = com.pva.excel.PvaExportDates.normalizeDateString(text);
        return dateOnly != null ? dateOnly : text;
    }

    private static String formatAmountHint(Number number) {
        return formatAmountHint(number, false);
    }

    private static String formatAmountHint(Number number, boolean outlineIntegerAmounts) {
        if (number == null) {
            return "";
        }
        if (outlineIntegerAmounts || isWholeNumber(number)) {
            return String.format("%,d", Math.round(number.doubleValue()));
        }
        return String.format("%,.2f", number.doubleValue());
    }

    private static String amountWidthHint(boolean outlineIntegerAmounts) {
        return outlineIntegerAmounts ? "000,000,000" : "000,000,000.00";
    }

    private static CellStyle amountExportStyle(PvaExportStyles styles, int band, boolean highlight,
                                               Number number, boolean outlineIntegerAmounts) {
        if (outlineIntegerAmounts) {
            return highlight ? styles.editableInteger : styles.integer(band);
        }
        if (isWholeNumber(number)) {
            return highlight ? styles.editableInteger : styles.integer(band);
        }
        return highlight ? styles.editableNumber : styles.number(band);
    }

    private static boolean isWholeNumber(Number number) {
        if (number instanceof Integer || number instanceof Long || number instanceof Short
                || number instanceof Byte) {
            return true;
        }
        if (number instanceof BigDecimal) {
            return ((BigDecimal) number).stripTrailingZeros().scale() <= 0;
        }
        double value = number.doubleValue();
        return Math.abs(value - Math.rint(value)) < 1e-9;
    }

    private static void hideInternalColumns(List<String> columns) {
        columns.removeIf(PvaReportService::isInternalColumn);
    }

    private static boolean isInternalColumn(String name) {
        if (name == null) {
            return false;
        }
        String n = name.trim();
        return "UploadTime".equalsIgnoreCase(n)
                || "VersionNo".equalsIgnoreCase(n)
                || "上传时间".equals(n)
                || "Seq".equalsIgnoreCase(n)
                || "匹配项目号".equals(n)
                || "ProjectLookup".equalsIgnoreCase(n)
                || n.startsWith("_");
    }

    private static TableSpec displayTableSpec(String reportKey) {
        if ("inventory".equals(reportKey)) {
            return PvaTableRegistry.require("rdInventory");
        }
        if ("doWip".equals(reportKey)) {
            return PvaTableRegistry.require("doWip");
        }
        try {
            return PvaTableRegistry.require(reportKey);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private LocalizedTable localize(String reportKey, List<String> columns, List<Map<String, Object>> rows) {
        List<PvaOriginalLayout.Col> layout = PvaOriginalLayout.columns(reportKey);
        if (layout != null) {
            return applyLayout(layout, rows);
        }
        TableSpec spec = displayTableSpec(reportKey);
        if (spec == null) {
            hideInternalColumns(columns);
            return new LocalizedTable(new ArrayList<String>(columns), rows);
        }
        Map<String, String> dbToHeader = new LinkedHashMap<String, String>();
        Set<String> usedHeaders = new HashSet<String>();
        for (ColumnDef col : spec.getColumns()) {
            if (isInternalColumn(col.getDbColumn()) || isInternalColumn(col.getExcelHeader())) {
                continue;
            }
            dbToHeader.put(col.getDbColumn(), uniqueHeader(col.getExcelHeader(), usedHeaders));
        }
        List<String> ordered = new ArrayList<String>();
        for (ColumnDef col : spec.getColumns()) {
            String header = dbToHeader.get(col.getDbColumn());
            if (header != null && !ordered.contains(header)) {
                ordered.add(header);
            }
        }
        List<Map<String, Object>> mapped = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> next = new LinkedHashMap<String, Object>();
            for (String header : ordered) {
                Object value = null;
                for (Map.Entry<String, String> entry : dbToHeader.entrySet()) {
                    if (header.equals(entry.getValue())) {
                        value = row.get(entry.getKey());
                        break;
                    }
                }
                next.put(header, value);
            }
            mapped.add(next);
        }
        return new LocalizedTable(ordered, mapped);
    }

    private static LocalizedTable applyLayout(List<PvaOriginalLayout.Col> layout,
                                              List<Map<String, Object>> rows) {
        Set<String> usedHeaders = new HashSet<String>();
        List<String> ordered = new ArrayList<String>();
        for (PvaOriginalLayout.Col col : layout) {
            ordered.add(uniqueHeader(col.header, usedHeaders));
        }
        List<Map<String, Object>> mapped = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> next = new LinkedHashMap<String, Object>();
            for (int i = 0; i < layout.size(); i++) {
                next.put(ordered.get(i), firstValue(row, layout.get(i).sources));
            }
            mapped.add(next);
        }
        return new LocalizedTable(ordered, mapped);
    }

    private static Object firstValue(Map<String, Object> row, String[] sources) {
        if (sources == null) {
            return null;
        }
        for (String source : sources) {
            if (source == null || source.isEmpty()) {
                continue;
            }
            Object value = row.get(source);
            if (value != null && !String.valueOf(value).trim().isEmpty()) {
                return value;
            }
        }
        return null;
    }

    private static String uniqueHeader(String header, Set<String> used) {
        if (used.add(header)) {
            return header;
        }
        int i = 2;
        while (!used.add(header + i)) {
            i++;
        }
        return header + i;
    }

    private static void addExportColumn(List<String> headers, List<String> valueKeys,
                                        String header, String valueKey) {
        if (isInternalColumn(header) || isInternalColumn(valueKey)) {
            return;
        }
        headers.add(header);
        valueKeys.add(valueKey);
    }

    private static void addTableColumns(List<String> headers, List<String> valueKeys, TableSpec spec) {
        for (ColumnDef column : spec.getColumns()) {
            addExportColumn(headers, valueKeys, column.getExcelHeader(), column.getDbColumn());
        }
    }

    private static int maxBlockColumns(List<ReportBlock> blocks) {
        int max = 1;
        for (ReportBlock block : blocks) {
            max = Math.max(max, block.columns.size());
        }
        return max;
    }

    private static void noteWidth(int[] widths, int col, String text) {
        if (col < 0 || col >= widths.length || text == null) {
            return;
        }
        int width = displayWidth(text);
        if (width > widths[col]) {
            widths[col] = width;
        }
    }

    private static int displayWidth(String text) {
        int width = 0;
        for (int i = 0; i < text.length(); i++) {
            width += text.charAt(i) > 255 ? 2 : 1;
        }
        return width;
    }

    private static void clearSheetRows(Sheet sheet) {
        clearSheetRowsFrom(sheet, 0);
    }

    private static void clearSheetRowsFrom(Sheet sheet, int fromRow) {
        int last = sheet.getLastRowNum();
        for (int i = last; i >= fromRow; i--) {
            Row row = sheet.getRow(i);
            if (row != null) {
                sheet.removeRow(row);
            }
        }
    }

    /** 库存明细：备注和长描述不按单元格内容撑开。 */
    private static void capInventoryNarrowColumns(List<String> headers, int[] widths) {
        if (headers == null || widths == null) {
            return;
        }
        for (int i = 0; i < headers.size() && i < widths.length; i++) {
            if (isInventoryNarrowColumn(headers.get(i))) {
                widths[i] = Math.min(widths[i] == 0 ? 12 : widths[i], 12);
            }
        }
    }

    private static boolean isInventoryNarrowColumn(String header) {
        return "备注".equals(header)
                || "消耗原因备注".equals(header)
                || "物料组描述".equals(header)
                || "TOP1机种描述".equals(header);
    }

    private static void applyColumnWidths(Sheet sheet, int colCount, int[] widths) {
        for (int i = 0; i < colCount; i++) {
            int chars = i < widths.length ? widths[i] : 10;
            int excel = Math.min(48, Math.max(10, chars + 3)) * 256;
            sheet.setColumnWidth(i, excel);
        }
    }

    private TableSpec tableSpec(String reportKey) {
        if ("doWip".equals(reportKey) || "opo".equals(reportKey)
                || "inventory".equals(reportKey) || "wip".equals(reportKey)) {
            return null;
        }
        String tableKey = "inventory".equals(reportKey) ? "rdInventory" : reportKey;
        try {
            return PvaTableRegistry.require(tableKey);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private static final class BomTop1Info {
        final String model;
        final String mainAlternateGroup;
        final BigDecimal demand;

        BomTop1Info(String model, String mainAlternateGroup, BigDecimal demand) {
            this.model = model == null ? "" : model;
            this.mainAlternateGroup = mainAlternateGroup == null ? "" : mainAlternateGroup;
            this.demand = demand == null ? BigDecimal.ZERO : demand;
        }
    }

    private static final class BomTop1Lookup {
        final Map<String, BomTop1Info> byMaterial = new HashMap<String, BomTop1Info>();
        final Map<String, BomTop1Info> byMaterialProject = new HashMap<String, BomTop1Info>();
    }

    private static final char BOM_TOP1_KEY_SEP = '\u001F';

    private BomTop1Lookup loadBomTop1Lookup(String versionNo, List<String> partNos) {
        return loadBomTop1Lookup(versionNo, partNos, true);
    }

    private BomTop1Lookup loadBomTop1Lookup(String versionNo, List<String> partNos, boolean allowFallback) {
        BomTop1Lookup lookup = new BomTop1Lookup();
        if (versionNo == null || versionNo.trim().isEmpty() || !tableExists("PVA_BomCatalog")) {
            return lookup;
        }
        String version = versionNo.trim();
        Set<String> wanted = new HashSet<String>();
        if (partNos != null) {
            for (String partNo : partNos) {
                String key = normalizePartNo(partNo);
                if (!key.isEmpty()) {
                    wanted.add(key);
                }
            }
        }
        jdbcTemplate.query(
                "SELECT MaterialNo, ProjectCode, Model, MainAlternateGroup, "
                        + "ROUND(SUM(ISNULL(SixMonthDemand, 0)), 0) AS DemandQty "
                        + "FROM dbo.PVA_BomCatalog WITH (NOLOCK) "
                        + "WHERE LTRIM(RTRIM(CONVERT(varchar(20), VersionNo))) = ? "
                        + "AND NULLIF(LTRIM(RTRIM(MaterialNo)), N'') IS NOT NULL "
                        + "GROUP BY MaterialNo, ProjectCode, Model, MainAlternateGroup",
                new Object[]{version},
                rs -> {
                    String material = normalizePartNo(rs.getString("MaterialNo"));
                    if (material.isEmpty() || (!wanted.isEmpty() && !wanted.contains(material))) {
                        return;
                    }
                    BigDecimal demand = rs.getBigDecimal("DemandQty");
                    if (demand == null) {
                        demand = BigDecimal.ZERO;
                    }
                    BomTop1Info candidate = new BomTop1Info(
                            stringValue(rs.getString("Model")),
                            stringValue(rs.getString("MainAlternateGroup")),
                            demand);
                    putBetterTop1(lookup.byMaterial, material, candidate);
                    String projectCode = stringValue(rs.getString("ProjectCode"));
                    putBetterTop1(lookup.byMaterialProject,
                            bomTop1ProjectKey(material, PvaProjectText.projectKey(projectCode, "")),
                            candidate);
                    putBetterTop1(lookup.byMaterialProject,
                            bomTop1ProjectKey(material, PvaProjectText.projectKey(projectCode, candidate.model)),
                            candidate);
                });
        if (lookup.byMaterial.isEmpty() && lookup.byMaterialProject.isEmpty() && allowFallback) {
            String fallback = latestInventoryTableVersion("PVA_BomCatalog", version);
            if (fallback != null) {
                return loadBomTop1Lookup(fallback, partNos, false);
            }
        }
        return lookup;
    }

    private static String bomTop1ProjectKey(String material, String projectKey) {
        return material + BOM_TOP1_KEY_SEP + (projectKey == null ? "" : projectKey);
    }

    private static void putBetterTop1(Map<String, BomTop1Info> bucket, String key, BomTop1Info candidate) {
        if (key == null || key.isEmpty() || candidate == null) {
            return;
        }
        BomTop1Info current = bucket.get(key);
        if (current == null || isBetterTop1(candidate, current)) {
            bucket.put(key, candidate);
        }
    }

    private static boolean isBetterTop1(BomTop1Info candidate, BomTop1Info current) {
        if (candidate.demand.compareTo(current.demand) > 0) {
            return true;
        }
        if (candidate.demand.compareTo(current.demand) < 0) {
            return false;
        }
        boolean candidateHasModel = !candidate.model.isEmpty();
        boolean currentHasModel = !current.model.isEmpty();
        if (candidateHasModel && !currentHasModel) {
            return true;
        }
        if (!candidateHasModel && currentHasModel) {
            return false;
        }
        return candidate.model.compareTo(current.model) < 0;
    }

    static BomTop1Info resolveBomTop1(BomTop1Lookup lookup, String material, String projectNo, String projectName) {
        if (lookup == null || material == null || material.isEmpty()) {
            return null;
        }
        String[] projectKeys = new String[]{
                PvaProjectText.projectKey(projectNo, projectName),
                PvaProjectText.projectKey(projectNo, ""),
                PvaProjectText.projectKey("", projectName)
        };
        for (String projectKey : projectKeys) {
            if (projectKey.isEmpty()) {
                continue;
            }
            BomTop1Info hit = lookup.byMaterialProject.get(bomTop1ProjectKey(material, projectKey));
            if (hit != null) {
                return hit;
            }
        }
        return lookup.byMaterial.get(material);
    }

    private Map<String, Set<String>> loadDistinctProjectsByMaterial(String versionNo, List<String> partNos,
                                                                    Map<String, Set<String>> uploadedProjects,
                                                                    List<Map<String, Object>> rows) {
        Map<String, Set<String>> result = new LinkedHashMap<String, Set<String>>();
        Set<String> wanted = new HashSet<String>();
        if (partNos != null) {
            for (String partNo : partNos) {
                String key = normalizePartNo(partNo);
                if (!key.isEmpty()) {
                    wanted.add(key);
                }
            }
        }
        mergeInventoryRowProjects(rows, result);
        if (uploadedProjects != null) {
            for (Map.Entry<String, Set<String>> entry : uploadedProjects.entrySet()) {
                if (!wanted.isEmpty() && !wanted.contains(entry.getKey())) {
                    continue;
                }
                mergeProjectKeys(result, entry.getKey(), entry.getValue());
            }
        }
        Map<String, Set<String>> mtrProjects = mtrProjectRepository.findDistinctProjectKeysByPartNos(partNos);
        for (Map.Entry<String, Set<String>> entry : mtrProjects.entrySet()) {
            mergeProjectKeys(result, normalizePartNo(entry.getKey()), entry.getValue());
        }
        mergeBomDistinctProjects(versionNo, wanted, result);
        mergePrDistinctProjects(versionNo, wanted, result);
        return result;
    }

    /** 同料号在库存里落到不同项目也计为多个项目（对齐 Excel 公用/专用规则）。 */
    private void mergeInventoryRowProjects(List<Map<String, Object>> rows, Map<String, Set<String>> result) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        for (Map<String, Object> row : rows) {
            String material = normalizePartNo(stringValue(row.get("MaterialNo")));
            if (material.isEmpty()) {
                continue;
            }
            String[] tokens = PvaProjectText.normalizeProjectNameNo(
                    firstNonEmpty(stringValue(row.get("ProjectName")), stringValue(row.get("项目"))),
                    firstNonEmpty(stringValue(row.get("ProjectNo")), stringValue(row.get("项目号"))));
            String projectKey = PvaProjectText.projectKey(tokens[1], tokens[0]);
            if (!projectKey.isEmpty()) {
                addProjectKey(result, material, projectKey);
            }
        }
    }

    private void mergeBomDistinctProjects(String versionNo, Set<String> wanted,
                                          Map<String, Set<String>> result) {
        if (versionNo == null || versionNo.trim().isEmpty() || !tableExists("PVA_BomCatalog")) {
            return;
        }
        jdbcTemplate.query(
                "SELECT MaterialNo, ProjectCode, Model FROM dbo.PVA_BomCatalog WITH (NOLOCK) "
                        + "WHERE LTRIM(RTRIM(CONVERT(varchar(20), VersionNo))) = ? "
                        + "AND NULLIF(LTRIM(RTRIM(MaterialNo)), N'') IS NOT NULL",
                new Object[]{versionNo.trim()},
                rs -> {
                    String material = normalizePartNo(rs.getString("MaterialNo"));
                    if (material.isEmpty() || (!wanted.isEmpty() && !wanted.contains(material))) {
                        return;
                    }
                    String key = PvaProjectText.projectKey(rs.getString("ProjectCode"), rs.getString("Model"));
                    if (!key.isEmpty()) {
                        addProjectKey(result, material, key);
                    }
                });
    }

    private void mergePrDistinctProjects(String versionNo, Set<String> wanted,
                                         Map<String, Set<String>> result) {
        if (versionNo == null || versionNo.trim().isEmpty() || !tableExists("PVA_Pr")) {
            return;
        }
        jdbcTemplate.query(
                "SELECT LTRIM(RTRIM(MaterialNo)) AS MaterialNo, "
                        + "LTRIM(RTRIM(MainMtrCode)) AS MainMtrCode, "
                        + "LTRIM(RTRIM(ProjectName)) AS ProjectName "
                        + "FROM dbo.PVA_Pr WITH (NOLOCK) "
                        + "WHERE LTRIM(RTRIM(CONVERT(varchar(20), VersionNo))) = ? "
                        + "AND NULLIF(LTRIM(RTRIM(ProjectName)), N'') IS NOT NULL "
                        + "AND UPPER(LTRIM(RTRIM(ProjectName))) <> N'NA'",
                new Object[]{versionNo.trim()},
                rs -> {
                    String[] parsed = PvaProjectText.parseBracketProject(rs.getString("ProjectName"));
                    String projectKey = PvaProjectText.projectKey(parsed[1], parsed[0]);
                    if (projectKey.isEmpty()) {
                        return;
                    }
                    addProjectKey(result, normalizePartNo(rs.getString("MaterialNo")), projectKey);
                    addProjectKey(result, normalizePartNo(rs.getString("MainMtrCode")), projectKey);
                });
    }

    private static void mergeProjectKeys(Map<String, Set<String>> target, String material,
                                         Set<String> keys) {
        if (material == null || material.isEmpty() || keys == null || keys.isEmpty()) {
            return;
        }
        Set<String> bucket = target.get(material);
        if (bucket == null) {
            bucket = new LinkedHashSet<String>();
            target.put(material, bucket);
        }
        bucket.addAll(keys);
    }

    private static void addProjectKey(Map<String, Set<String>> target, String material, String projectKey) {
        if (material == null || material.isEmpty() || projectKey == null || projectKey.isEmpty()) {
            return;
        }
        Set<String> bucket = target.get(material);
        if (bucket == null) {
            bucket = new LinkedHashSet<String>();
            target.put(material, bucket);
        }
        bucket.add(projectKey);
    }

    private void applyBomTop1Fields(Map<String, Object> row, BomTop1Info top1) {
        if (top1 == null) {
            return;
        }
        if (!top1.model.isEmpty()) {
            row.put("Model", top1.model);
            row.put("TOP1机种描述", top1.model);
        }
        if (!top1.mainAlternateGroup.isEmpty()) {
            row.put("MainAlternateGroup", top1.mainAlternateGroup);
            row.put("大替代组", top1.mainAlternateGroup);
        }
        row.put("Top1DemandQty", top1.demand);
        row.put("TOP1需求数量", top1.demand);
    }

    private void applySharedType(Map<String, Object> row, Set<String> projectKeys) {
        String stored = firstNonEmpty(
                stringValue(row.get("SharedType")),
                stringValue(row.get("公用/专用"))).trim();
        if (!stored.isEmpty() && !"NA".equalsIgnoreCase(stored)) {
            return;
        }
        int count = projectKeys == null ? 0 : projectKeys.size();
        String sharedType = PvaProjectText.sharedTypeForProjectCount(count);
        row.put("SharedType", sharedType);
        row.put("公用/专用", sharedType);
    }

    private String latestInventoryTableVersion(String tableName, String currentVersion) {
        if (!tableExists(tableName)) {
            return null;
        }
        try {
            String latest = jdbcTemplate.queryForObject(
                    "SELECT MAX(VersionNo) FROM dbo." + tableName, String.class);
            if (latest == null || latest.trim().isEmpty() || latest.equals(currentVersion)) {
                return null;
            }
            return latest.trim();
        } catch (Exception e) {
            return null;
        }
    }

    /** 汇总查询 / 单表导出 / 导出全部：与 loadFacts 同一套 -OB 归并；仅项目清单原样。 */
    private void applyReportObMerge(String reportKey, List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty() || "projectList".equals(reportKey)) {
            return;
        }
        PvaReportObMerge.mergeQueryRows(reportKey, rows, loadProjectInfos());
    }

    private void enrichDetailRows(String reportKey, List<Map<String, Object>> rows,
                                  String versionNo, boolean forExport) {
        if ("wip".equals(reportKey)) {
            enrichWipRows(rows);
            filterWipDetailRows(rows);
            return;
        }
        if ("doWip".equals(reportKey)) {
            enrichDoWipRows(rows);
            filterDoWipDetailRows(rows);
            return;
        }
        if (!"opo".equals(reportKey) && !"inventory".equals(reportKey)) {
            return;
        }
        if ("inventory".equals(reportKey)) {
            importService.fillInventoryProjectsInMemory(rows, versionNo);
            importService.fillInventoryCarryFieldsFromPrev(rows, versionNo);
        } else {
            importService.fillOpoProjectsInMemory(rows, versionNo);
            importService.fillOpoCarryFieldsFromPrev(rows, versionNo);
        }
        List<String> partNos = PvaMtrProjectRepository.distinctPartNos(rows);
        resolveMaterialProjectNamesToNos();
        Map<String, Set<String>> uploadedProjects = findUploadedProjectNos(
                "opo".equals(reportKey) ? "OPO" : "库存");
        Map<String, MaterialFieldRef> categoryByField = loadCategoryByMaterialField();
        Map<String, String> categoryDescByFieldCat = loadCategoryDescByFieldAndCategory();
        Map<String, String> ownershipByPlantWh = loadOwnershipByPlantWarehouse();
        Map<String, Map<String, String>> projectInfos = loadProjectInfos();
        BomTop1Lookup bomTop1Lookup = "inventory".equals(reportKey) || "opo".equals(reportKey)
                ? loadBomTop1Lookup(versionNo, partNos) : null;
        Map<String, Set<String>> distinctProjectsByMaterial = "inventory".equals(reportKey)
                ? loadDistinctProjectsByMaterial(versionNo, partNos, uploadedProjects, rows) : Collections.emptyMap();
        OpoCategoryContext opoCategoryCtx = "opo".equals(reportKey)
                ? loadOpoCategoryContext(versionNo, rows) : null;
        for (Map<String, Object> row : rows) {
            String partNo = stringValue(row.get("MaterialNo")).trim();
            Set<String> mappedNos = uploadedProjects.get(normalizePartNo(partNo));
            String[] projectTokens = PvaProjectText.normalizeProjectNameNo(
                    firstNonEmpty(stringValue(row.get("ProjectName")), stringValue(row.get("项目"))),
                    firstNonEmpty(stringValue(row.get("ProjectNo")), stringValue(row.get("项目号"))));
            String storedName = projectTokens[0];
            String storedNo = projectTokens[1];
            boolean stored = !isBlankOrNa(storedNo) || !isBlankOrNa(storedName);
            String projectNo;
            if (stored) {
                projectNo = firstNonEmpty(storedNo, storedName);
            } else {
                projectNo = "";
            }
            Map<String, String> info = resolveRowProjectInfo(projectInfos, reportKey, row,
                    storedName, storedNo, projectNo);
            String projectName = stored
                    ? firstNonEmpty(info.get("projectName"), firstNonEmpty(storedName, projectNo))
                    : "";
            if ("inventory".equals(reportKey) && isInventoryProjectManual(row) && !isBlankOrNa(storedName)) {
                projectName = storedName;
            }
            String resolvedNo = stored
                    ? firstNonEmpty(info.get("projectNo"), firstNonEmpty(storedNo, projectNo))
                    : "";
            row.put("ProjectLookup", projectNo);
            row.put("匹配项目号", mappedNos == null || mappedNos.isEmpty()
                    ? "" : String.join(",", mappedNos));
            row.put("项目", projectName);
            if ("inventory".equals(reportKey)) {
                row.put("ProjectName", projectName);
                row.put("ProjectNo", resolvedNo);
            }
            if ("opo".equals(reportKey)) {
                row.put("ProjectName", projectName);
                row.put("ProjectNo", resolvedNo);
            }
                row.put("周别", weekLabel(row.get("UploadTime")));
            row.put("物料号", partNo);
            row.put("项目组", naIfEmpty(PvaProjectText.normalizeProductGroup(info.get("productGroup4"))));
            row.put("PDM", naIfEmpty(info.get("pdm")));
            row.put("PM", naIfEmpty(info.get("pm")));
            row.put("MC", naIfEmpty(info.get("mc")));
            row.put("Mc", naIfEmpty(info.get("mc")));
            if ("inventory".equals(reportKey) || "opo".equals(reportKey)) {
                row.put("PC", naIfEmpty(info.get("pc")));
                row.put("Pc", naIfEmpty(info.get("pc")));
            }
            if ("opo".equals(reportKey)) {
                row.put("项目号", firstNonEmpty(resolvedNo, isBlankOrNa(storedNo) ? "" : storedNo));
                String cancelFlag = firstNonEmpty(row.get("CancelFlag"), row.get("是否取消"));
                if (isBlankOrNa(cancelFlag)) {
                    cancelFlag = "无法取消";
                }
                row.put("是否取消", cancelFlag);
                row.put("CancelFlag", cancelFlag);
                row.put("备注", firstNonEmpty(row.get("McRemark"),
                        firstNonEmpty(row.get("Remark"), row.get("备注"))));
                row.put("采购回复", firstNonEmpty(row.get("PurchaseReply"), row.get("采购回复")));
                row.put("LastSubmitUser", row.get("LastSubmitUser"));
                row.put("LastSubmitTime", row.get("LastSubmitTime"));
                row.put("UpdatedFlag", row.get("UpdatedFlag"));
            } else {
                row.put("项目号", resolvedNo);
            }
            row.put("是否转产", info.get("transferStatus"));
            row.put("状态2", info.get("status2"));
            row.put("项目阶段", info.get("phase"));
            if ("opo".equals(reportKey)) {
                row.put("物料分类", "400G OFC-EMLITFLN/Sipho".equals(projectName) ? "PIC" : "原材料");
                row.put("工厂", plantCity(row.get("CompanyCode")));
                row.put("归属", stringValue(row.get("CompanyCode")));
                applyOpoValue(row);
                row.put("状态", info.get("status2"));
                String purchaseOrder = stringValue(
                        firstNonEmpty(row.get("PurchaseOrder"), row.get("采购订单"))).trim();
                row.put("是否策略", opoStrategyFlag(purchaseOrder));
                applyOpoCategoryFields(row, opoCategoryCtx);
                BomTop1Info opoTop1 = resolveBomTop1(
                        bomTop1Lookup, normalizePartNo(partNo), resolvedNo, projectName);
                if (opoTop1 != null && !opoTop1.model.isEmpty()) {
                    java.math.BigDecimal demand = opoTop1.demand == null
                            ? java.math.BigDecimal.ZERO : opoTop1.demand;
                    row.put("总需求 TOP1 项目（6个月）",
                            opoTop1.model + " " + demand.stripTrailingZeros().toPlainString());
                }
            } else {
                String plant = stringValue(row.get("Plant")).trim();
                String warehouse = stringValue(row.get("StorageLocation")).trim();
                row.put("辅助列", plant + partNo);
                applyMaterialCategoryReference(row, categoryByField, categoryDescByFieldCat);
                row.put("物料分类", PvaStockKind.of(row));
                row.put("归属", resolvePlantOwnership(plant, warehouse, ownershipByPlantWh));
                BigDecimal qty = decimalValue(row.get("StockQty"));
                BigDecimal amt = decimalValue(row.get("GroupTotalAmt"));
                row.put("价值-本月", amt);
                row.put("单价", divide(amt, qty));
                if (stringValue(row.get("品类")).isEmpty()) {
                    row.put("品类", firstNonEmpty(row.get("CategoryL1"), row.get("CategoryL3")));
                }
                if (stringValue(row.get("物料组描述")).isEmpty()) {
                    row.put("物料组描述", row.get("MaterialGroupDesc"));
                }
                row.put("状态", info.get("status2"));
                BigDecimal withinYear = sumDecimals(row,
                        "AmtWithin30Days", "Amt31To60Days", "Amt61To90Days",
                        "AmtWithin180Days", "Amt181To360Days");
                BigDecimal overYear = sumDecimals(row, "Amt361To540Days", "AmtOver541Days");
                row.put("<1年金额", withinYear);
                row.put(">1年金额", overYear);
                row.put("是否策略", "9039".equals(warehouse) ? "是" : "否");
                applyBomTop1Fields(row, resolveBomTop1(
                        bomTop1Lookup, normalizePartNo(partNo), resolvedNo, projectName));
            }
        }
        if ("inventory".equals(reportKey)) {
            if (forExport) {
                inventoryRuleService.applyForExport(rows, versionNo);
            } else {
                inventoryRuleService.apply(rows, versionNo, false);
            }
            for (Map<String, Object> row : rows) {
                String partNo = normalizePartNo(stringValue(row.get("MaterialNo")));
                applySharedType(row, distinctProjectsByMaterial.get(partNo));
            }
        }
    }

    private Map<String, Set<String>> findUploadedProjectNos(String matchType) {
        Map<String, Set<String>> all = new HashMap<String, Set<String>>();
        boolean hasMatchType = columnExists("PVA_MaterialProject", "MatchType");
        String sql = "SELECT DISTINCT LTRIM(RTRIM(MaterialNo)) AS MaterialNo, "
                + "LTRIM(RTRIM(ProjectNo)) AS ProjectNo "
                + "FROM dbo.PVA_MaterialProject "
                + "WHERE NULLIF(LTRIM(RTRIM(MaterialNo)), N'') IS NOT NULL "
                + "AND NULLIF(LTRIM(RTRIM(ProjectNo)), N'') IS NOT NULL";
        if (hasMatchType && matchType != null && !matchType.trim().isEmpty()) {
            sql += " AND MatchType LIKE ?";
        }
        try {
            Object[] args = hasMatchType && matchType != null && !matchType.trim().isEmpty()
                    ? new Object[]{"%" + matchType.trim() + "%"}
                    : new Object[0];
            jdbcTemplate.query(sql, args, rs -> {
                String material = normalizePartNo(rs.getString("MaterialNo"));
                String project = stringValue(rs.getString("ProjectNo")).trim();
                if (material.isEmpty() || project.isEmpty()) {
                    return;
                }
                Set<String> nos = all.get(material);
                if (nos == null) {
                    nos = new LinkedHashSet<String>();
                    all.put(material, nos);
                }
                nos.add(project);
            });
        } catch (Exception ignored) {
            return new HashMap<String, Set<String>>();
        }
        return all;
    }

    /**
     * 物料号项目表里「项目号」列现在填的是项目名称，先按项目清单换成正式项目号再匹配。
     */
    private void resolveMaterialProjectNamesToNos() {
        if (materialProjectNosResolved) {
            return;
        }
        synchronized (this) {
            if (materialProjectNosResolved) {
                return;
            }
            try {
                int updated = jdbcTemplate.update(
                        "UPDATE mp SET mp.ProjectNo = x.ProjectNo "
                                + "FROM dbo.PVA_MaterialProject mp "
                                + "CROSS APPLY ("
                                + "  SELECT TOP 1 LTRIM(RTRIM(pl.ProjectNo)) AS ProjectNo "
                                + "  FROM dbo.PVA_ProjectList pl "
                                + "  WHERE NULLIF(LTRIM(RTRIM(pl.ProjectNo)), N'') IS NOT NULL "
                                + "  AND ("
                                + "    LTRIM(RTRIM(pl.ProjectNo)) = LTRIM(RTRIM(mp.ProjectNo)) "
                                + "    OR LTRIM(RTRIM(pl.ProjectName)) = LTRIM(RTRIM(mp.ProjectNo)) "
                                + "    OR LTRIM(RTRIM(pl.ProjectCode)) = LTRIM(RTRIM(mp.ProjectNo)) "
                                + "    OR LTRIM(RTRIM(pl.ProjectAlias)) = LTRIM(RTRIM(mp.ProjectNo))"
                                + "  ) "
                                + "  ORDER BY CASE "
                                + "    WHEN LTRIM(RTRIM(pl.ProjectNo)) = LTRIM(RTRIM(mp.ProjectNo)) THEN 0 "
                                + "    WHEN LTRIM(RTRIM(pl.ProjectName)) = LTRIM(RTRIM(mp.ProjectNo)) THEN 1 "
                                + "    ELSE 2 END"
                                + ") x "
                                + "WHERE LTRIM(RTRIM(mp.ProjectNo)) <> x.ProjectNo");
                log.info("PVA_MaterialProject ProjectNo resolved from project name: {} rows", updated);
            } catch (Exception e) {
                log.warn("resolve PVA_MaterialProject ProjectNo failed: {}", e.getMessage());
            }
            materialProjectNosResolved = true;
        }
    }

    private boolean columnExists(String tableName, String columnName) {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM sys.columns c "
                        + "INNER JOIN sys.tables t ON t.object_id = c.object_id "
                        + "WHERE t.name = ? AND c.name = ?",
                Integer.class, tableName, columnName);
        return count != null && count.intValue() > 0;
    }

    private String pickDisplayProjectNo(Set<String> mappedNos, Map<String, Map<String, String>> projectInfos) {
        if (mappedNos == null || mappedNos.isEmpty()) {
            return null;
        }
        for (String projectNo : mappedNos) {
            Map<String, String> info = projectInfo(projectInfos, projectNo);
            if (info != null && !firstNonEmpty(info.get("projectName"), "").isEmpty()) {
                return projectNo;
            }
        }
        return mappedNos.iterator().next();
    }

    private Map<String, String> findUploadedCategories(List<String> partNos) {
        Map<String, String> all = new HashMap<String, String>();
        try {
            jdbcTemplate.query(
                    "SELECT MaterialNo, MaterialCategory FROM ("
                            + "SELECT DISTINCT LTRIM(RTRIM(MaterialNo)) AS MaterialNo, "
                            + "LTRIM(RTRIM(MaterialCategory)) AS MaterialCategory "
                            + "FROM dbo.PVA_MaterialCategory "
                            + "WHERE NULLIF(LTRIM(RTRIM(MaterialNo)), N'') IS NOT NULL "
                            + "AND NULLIF(LTRIM(RTRIM(MaterialCategory)), N'') IS NOT NULL"
                            + ") t ORDER BY MaterialNo, MaterialCategory",
                    rs -> {
                        String material = normalizePartNo(rs.getString("MaterialNo"));
                        String category = stringValue(rs.getString("MaterialCategory")).trim();
                        if (!material.isEmpty() && !category.isEmpty()) {
                            all.putIfAbsent(material, category);
                        }
                    });
        } catch (Exception ignored) {
            return new HashMap<String, String>();
        }
        if (partNos == null || partNos.isEmpty()) {
            return all;
        }
        Map<String, String> result = new HashMap<String, String>();
        for (String partNo : partNos) {
            String key = normalizePartNo(partNo);
            String category = all.get(key);
            if (category != null) {
                result.put(key, category);
            }
        }
        return result;
    }

    private Map<String, String> emptyProjectInfo() {
        Map<String, String> result = new HashMap<String, String>();
        result.put("productGroup4", "NA");
        result.put("mc", "NA");
        result.put("pm", "NA");
        result.put("pdm", "NA");
        result.put("projectNo", "");
        result.put("phase", "");
        result.put("transferStatus", "");
        result.put("status2", "");
        return result;
    }

    private Map<String, String> projectInfo(Map<String, Map<String, String>> all, String project) {
        if (project == null || "NA".equalsIgnoreCase(project.trim())) {
            return emptyProjectInfo();
        }
        Map<String, String> found = all.get(project.trim());
        return found == null ? emptyProjectInfo() : found;
    }

    private Map<String, Map<String, String>> loadProjectInfos() {
        Map<String, Map<String, String>> cached = cachedProjectInfos;
        if (cached != null) {
            return cached;
        }
        synchronized (this) {
            if (cachedProjectInfos != null) {
                return cachedProjectInfos;
            }
            cachedProjectInfos = loadProjectInfosUncached();
            return cachedProjectInfos;
        }
    }

    private Map<String, Map<String, String>> loadProjectInfosUncached() {
        Map<String, Map<String, String>> result = new HashMap<String, Map<String, String>>();
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT ProjectCode, ProjectName, ProjectNo, ProjectNameMerged, MfgProjectName, "
                        + "ProjectAlias, Pdm, Pdm2, Pm2, Mc, Pc, ProductGroup4, "
                        + "Phase, TransferStatus, Status2 FROM dbo.PVA_ProjectList");
        for (Map<String, Object> row : rows) {
            Map<String, String> info = new HashMap<String, String>();
            info.put("productGroup4", stringValue(row.get("ProductGroup4")));
            info.put("mc", stringValue(row.get("Mc")));
            info.put("pc", stringValue(row.get("Pc")));
            info.put("pm", stringValue(row.get("Pm2")));
            info.put("pdm", firstNonEmpty(stringValue(row.get("Pdm2")), stringValue(row.get("Pdm"))));
            info.put("projectNo", PvaProjectText.canonicalProjectNo(
                    stringValue(row.get("ProjectNo")), stringValue(row.get("ProjectCode"))));
            info.put("projectName", stringValue(row.get("ProjectName")));
            info.put("phase", stringValue(row.get("Phase")));
            info.put("transferStatus", stringValue(row.get("TransferStatus")));
            info.put("status2", stringValue(row.get("Status2")));
            String code = stringValue(row.get("ProjectCode")).trim();
            String name = stringValue(row.get("ProjectName")).trim();
            String projectNo = stringValue(info.get("projectNo")).trim();
            putProjectInfoKey(result, code, info);
            putProjectInfoKey(result, name, info);
            putProjectInfoKey(result, projectNo, info);
            String legacyNo = stringValue(row.get("ProjectNo")).trim();
            if (!legacyNo.isEmpty() && !legacyNo.equals(projectNo)) {
                putProjectInfoKey(result, legacyNo, info);
            }
            String merged = stringValue(row.get("ProjectNameMerged")).trim();
            putProjectInfoKey(result, merged, info);
            String mfg = stringValue(row.get("MfgProjectName")).trim();
            putProjectInfoKey(result, mfg, info);
            String alias = stringValue(row.get("ProjectAlias")).trim();
            putProjectInfoAliasKey(result, alias, info, projectNo, legacyNo);
            String baseNo = PvaProjectText.stripObProjectNoSuffix(projectNo);
            if (!baseNo.isEmpty()) {
                if (projectNo.equalsIgnoreCase(baseNo)) {
                    result.put(baseNo, info);
                } else if (PvaProjectText.hasObProjectNoSuffix(projectNo)) {
                    result.putIfAbsent(baseNo, info);
                }
            }
            String baseCode = PvaProjectText.stripObProjectNoSuffix(code);
            if (!baseCode.isEmpty()) {
                if (code.equalsIgnoreCase(baseCode)) {
                    result.put(baseCode, info);
                } else if (PvaProjectText.hasObProjectNoSuffix(code)) {
                    result.putIfAbsent(baseCode, info);
                }
            }
        }
        return result;
    }

    private static void putProjectInfoKey(Map<String, Map<String, String>> result, String key,
                                          Map<String, String> info) {
        if (key == null || key.isEmpty() || "NA".equalsIgnoreCase(key)) {
            return;
        }
        result.putIfAbsent(key, info);
    }

    /** 与 OPO completeOpoProject 一致：alias 键优先归 ProjectNo=alias 的主项目行。 */
    private static void putProjectInfoAliasKey(Map<String, Map<String, String>> result, String alias,
                                               Map<String, String> info, String canonicalNo,
                                               String rawNo) {
        if (alias.isEmpty()) {
            return;
        }
        if (alias.equals(canonicalNo) || alias.equals(rawNo)) {
            result.put(alias, info);
        } else {
            result.putIfAbsent(alias, info);
        }
    }

    private static final Set<String> WIP_DETAIL_PLANTS = new HashSet<String>(
            Arrays.asList("1000", "5000"));

    /** WIP 明细：工厂 1000/5000，且只保留工单归类为正常 WIP 的行。 */
    private void filterWipDetailRows(List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        rows.removeIf(row -> {
            if (row == null) {
                return true;
            }
            String plant = normalizeWipPlant(stringValue(row.get("Plant")));
            if (!WIP_DETAIL_PLANTS.contains(plant)) {
                return true;
            }
            String kind = stringValue(row.get("工单归类")).trim();
            if (kind.isEmpty()) {
                kind = wipKindFromWoType(firstNonEmpty(row.get("WoType"), row.get("工单类型")));
            }
            return !"正常WIP".equals(kind);
        });
    }

    /** 工单归类 = IF(工单类型="", "", "正常WIP")，L4 即 WoType。 */
    private static String wipKindFromWoType(Object woType) {
        if (woType == null) {
            return "";
        }
        return String.valueOf(woType).trim().isEmpty() ? "" : "正常WIP";
    }

    private static String normalizeWipPlant(String raw) {
        if (raw == null) {
            return "";
        }
        String text = raw.trim().replace(".", "");
        return text.length() >= 4 ? text.substring(0, 4) : text;
    }

    private void filterDoWipDetailRows(List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        rows.removeIf(row -> row != null && isDoWipSummaryRow(row));
    }

    private static boolean isDoWipSummaryRow(Map<String, Object> row) {
        String order = plainText(firstMapValue(row, "OrderNo", "订单"));
        String desc = plainText(firstMapValue(row, "Description", "描述"));
        return order.isEmpty() || order.contains("合计") || desc.contains("合计");
    }

    private static String plainText(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

    private void enrichDoWipRows(List<Map<String, Object>> rows) {
        if (rows == null) {
            return;
        }
        for (Map<String, Object> row : rows) {
            coerceDoWipDate(row, "CreateDate", "创建日期");
            coerceDoWipDate(row, "ActualReleaseDate", "实际下达日期");
            coerceDoWipDecimal(row, "TotalActualCost", "总实际成本");
            coerceDoWipDecimal(row, "ActualCostDebit", "实际成本借方");
            coerceDoWipDecimal(row, "ActualCostCredit", "实际成本贷方");
            coerceDoWipDecimal(row, "PlannedOutputQty", "计划的输出数量");
            coerceDoWipDecimal(row, "ActualOutputQty", "实际输出数量");
        }
    }

    private static void coerceDoWipDecimal(Map<String, Object> row, String dbKey, String displayKey) {
        Object raw = firstMapValue(row, dbKey, displayKey);
        if (raw instanceof Number) {
            return;
        }
        Number parsed = toNumber(raw);
        if (parsed == null) {
            return;
        }
        BigDecimal value = parsed instanceof BigDecimal ? (BigDecimal) parsed
                : BigDecimal.valueOf(parsed.doubleValue());
        row.put(dbKey, value);
        row.put(displayKey, value);
    }

    private void coerceDoWipDate(Map<String, Object> row, String dbKey, String displayKey) {
        Object raw = firstMapValue(row, dbKey, displayKey);
        if (raw instanceof java.util.Date || raw instanceof Timestamp || raw instanceof java.sql.Date) {
            return;
        }
        if (raw == null || stringValue(raw).trim().isEmpty()) {
            return;
        }
        Object parsed = com.pva.excel.CellValues.fromText(stringValue(raw), com.pva.excel.ColumnType.DATE);
        if (parsed != null) {
            row.put(dbKey, parsed);
            row.put(displayKey, parsed);
        }
    }

    private void enrichWipRows(List<Map<String, Object>> rows) {
        Map<String, Map<String, String>> projects = loadProjectInfos();
        for (Map<String, Object> row : rows) {
            String projectCode = PvaProjectText.stripObProjectNoSuffix(
                    stringValue(row.get("ProjectCode")).trim());
            String projectName = stringValue(row.get("ProjectName")).trim();
            Map<String, String> project = projects.get(projectCode);
            if (project == null) {
                project = projects.get(projectName);
            }
            if (project == null) {
                project = emptyProjectInfo();
            }
            String projectNo = firstNonEmpty(project.get("projectNo"), projectCode);
            row.put("周别", weekLabel(row.get("UploadTime")));
            row.put("产品组", naIfEmpty(project.get("productGroup4")));
            row.put("PDM", naIfEmpty(project.get("pdm")));
            Object woType = firstNonEmpty(row.get("WoType"), row.get("工单类型"));
            row.put("工单类型", woType);
            row.put("工单归类", wipKindFromWoType(woType));
            row.put("项目号", projectNo);
            row.put("项目代码", projectCode);
            row.put("项目名称", firstNonEmpty(projectName, project.get("projectName")));
            if (stringValue(row.get("ProjectGroup")).trim().isEmpty()) {
                row.put("项目组", naIfEmpty(project.get("mc")));
            }
            Object wipAmt = row.get("WipTotalAmt");
            row.put("本周WIP总金额", wipAmt);
            row.put("差异", wipAmt);
        }
    }

    private static Object firstMapValue(Map<String, Object> row, String... keys) {
        if (row == null || keys == null) {
            return null;
        }
        for (String key : keys) {
            if (key == null) {
                continue;
            }
            Object value = row.get(key);
            if (value != null && !"".equals(String.valueOf(value).trim())) {
                return value;
            }
        }
        for (String key : keys) {
            if (key == null) {
                continue;
            }
            for (Map.Entry<String, Object> entry : row.entrySet()) {
                if (entry.getKey() != null && key.equalsIgnoreCase(entry.getKey())) {
                    Object value = entry.getValue();
                    if (value != null && !"".equals(String.valueOf(value).trim())) {
                        return value;
                    }
                }
            }
        }
        return null;
    }

    private String stringValue(Object value) {
        return value == null ? "" : String.valueOf(value);
    }

    private static String naIfEmpty(String value) {
        return value == null || value.trim().isEmpty() ? "NA" : value;
    }

    private static String normalizePartNo(String value) {
        return value == null ? "" : value.trim().replace(" ", "").replace("\u00A0", "");
    }

    /** 库存行：手工改项优先用库内项目名（如 TEST）查清单，避免陈旧 ProjectNo 指错 MC/PC。 */
    private Map<String, String> resolveRowProjectInfo(Map<String, Map<String, String>> projectInfos,
                                                      String reportKey, Map<String, Object> row,
                                                      String storedName, String storedNo, String projectNo) {
        if (isBlankOrNa(projectNo) && isBlankOrNa(storedName)) {
            return emptyProjectInfo();
        }
        if ("inventory".equals(reportKey) && !isBlankOrNa(storedName)) {
            Map<String, String> byName = projectInfo(projectInfos, storedName);
            if (!projectInfoEmpty(byName)) {
                return byName;
            }
        }
        Map<String, String> info = projectInfo(projectInfos, projectNo);
        if (!projectInfoEmpty(info)) {
            return info;
        }
        if (!isBlankOrNa(storedName)) {
            info = projectInfo(projectInfos, storedName);
            if (!projectInfoEmpty(info)) {
                return info;
            }
        }
        if (!isBlankOrNa(storedNo) && !storedNo.equals(projectNo)) {
            info = projectInfo(projectInfos, storedNo);
            if (!projectInfoEmpty(info)) {
                return info;
            }
        }
        return emptyProjectInfo();
    }

    private static boolean projectInfoEmpty(Map<String, String> info) {
        if (info == null || info.isEmpty()) {
            return true;
        }
        return isBlankOrNa(info.get("mc")) && isBlankOrNa(info.get("pc"))
                && isBlankOrNa(info.get("projectName")) && isBlankOrNa(info.get("projectNo"));
    }

    private boolean isInventoryProjectManual(Map<String, Object> row) {
        if (row == null) {
            return false;
        }
        Object flag = row.get("ProjectManual");
        if (flag instanceof Number) {
            return ((Number) flag).intValue() != 0;
        }
        if (flag instanceof Boolean) {
            return (Boolean) flag;
        }
        String text = stringValue(flag).trim();
        return "1".equals(text) || "true".equalsIgnoreCase(text) || "Y".equalsIgnoreCase(text);
    }

    private static boolean isBlankOrNa(String value) {
        return value == null || value.trim().isEmpty() || "NA".equalsIgnoreCase(value.trim());
    }

    private static String firstNonEmpty(Object first, Object second) {
        String a = first == null ? "" : String.valueOf(first).trim();
        if (!a.isEmpty()) {
            return a;
        }
        return second == null ? "" : String.valueOf(second).trim();
    }

    /**
     * OPO：物料组描述=主数据三级品类；品类=①上月 ②品类表 MaterialGroupCode 或 MaterialGroupDesc（多行取首条）。
     */
    private void applyOpoCategoryFields(Map<String, Object> row, OpoCategoryContext ctx) {
        if (ctx == null) {
            return;
        }
        String partNo = opoMaterialNoFromRow(row);
        String matKey = CellValues.partMatchKey(partNo);
        OpoMasterCategoryRef master = resolveOpoMasterRef(ctx, partNo);
        applyOpoMaterialGroupDescFromMaster(row, master);
        String category = stringValue(row.get("品类")).trim();
        if (category.isEmpty() && !matKey.isEmpty()) {
            category = stringValue(ctx.prevCategoryByMat.get(matKey)).trim();
        }
        if (category.isEmpty()) {
            category = lookupOpoCategoryFromTable(ctx, row, master);
        }
        if (!category.isEmpty()) {
            row.put("品类", category);
        }
    }

    /** OPO「物料组描述」= 主数据三级品类（CategoryL3）；无则不改列，不用 OPO MaterialGroup。 */
    private static void applyOpoMaterialGroupDescFromMaster(Map<String, Object> row,
                                                            OpoMasterCategoryRef master) {
        if (master == null || master.categoryL3.isEmpty()) {
            return;
        }
        row.put("MaterialGroupDesc", master.categoryL3);
        row.put("物料组描述", master.categoryL3);
    }

    /** OPO 行料号：采购订单/明细里的物料号，规整后与主数据 MaterialNo 对齐。 */
    private static String opoMaterialNoFromRow(Map<String, Object> row) {
        if (row == null) {
            return "";
        }
        Object raw = row.get("MaterialNo");
        if (raw == null || String.valueOf(raw).trim().isEmpty()) {
            raw = row.get("物料号");
        }
        String text = CellValues.normalizePartNo(raw == null ? null : String.valueOf(raw));
        if (!text.isEmpty()) {
            return text;
        }
        return raw == null ? "" : String.valueOf(raw).trim();
    }

    private static OpoMasterCategoryRef resolveOpoMasterRef(OpoCategoryContext ctx, String materialNo) {
        if (ctx == null || ctx.masterByMat == null || materialNo == null) {
            return null;
        }
        String raw = materialNo.trim();
        if (raw.isEmpty()) {
            return null;
        }
        String[] keys = new String[]{
                CellValues.partMatchKey(raw),
                CellValues.partMatchKeyKeepRevision(raw),
                raw.toUpperCase(java.util.Locale.ROOT),
                raw
        };
        for (String key : keys) {
            if (key == null || key.isEmpty()) {
                continue;
            }
            OpoMasterCategoryRef hit = ctx.masterByMat.get(key);
            if (hit != null) {
                return hit;
            }
        }
        return null;
    }

    private String lookupOpoCategoryFromTable(OpoCategoryContext ctx, Map<String, Object> row,
                                              OpoMasterCategoryRef master) {
        if (ctx == null) {
            return "";
        }
        LinkedHashSet<String> groupCodes = new LinkedHashSet<String>();
        if (master != null) {
            addIfNotEmpty(groupCodes, master.materialGroup1);
            addIfNotEmpty(groupCodes, master.purchaseGroup);
        }
        addIfNotEmpty(groupCodes, stringValue(firstNonEmpty(row.get("MaterialGroup"), row.get("物料组"))));
        for (String code : groupCodes) {
            String hit = lookupCategoryByGroupCode(ctx.categoryByGroupCode, code);
            if (!hit.isEmpty()) {
                return hit;
            }
        }
        if (master != null && !master.categoryL3.isEmpty()) {
            String hit = lookupCategoryByGroupDesc(ctx.categoryByGroupDesc, master.categoryL3);
            if (!hit.isEmpty()) {
                return hit;
            }
        }
        String desc = stringValue(firstNonEmpty(row.get("物料组描述"), row.get("MaterialGroupDesc"))).trim();
        return lookupCategoryByGroupDesc(ctx.categoryByGroupDesc, desc);
    }

    private static void addIfNotEmpty(Set<String> target, String value) {
        if (value == null) {
            return;
        }
        String trimmed = value.trim();
        if (!trimmed.isEmpty()) {
            target.add(trimmed);
        }
    }

    private static String lookupCategoryByGroupCode(Map<String, String> map, String groupCode) {
        if (map == null || map.isEmpty() || groupCode == null || groupCode.trim().isEmpty()) {
            return "";
        }
        String hit = map.get(normalizeCategoryLookupKey(groupCode));
        return hit == null ? "" : hit.trim();
    }

    private static String lookupCategoryByGroupDesc(Map<String, String> map, String groupDesc) {
        if (map == null || map.isEmpty() || groupDesc == null || groupDesc.trim().isEmpty()) {
            return "";
        }
        String hit = map.get(normalizeCategoryLookupKey(groupDesc));
        return hit == null ? "" : hit.trim();
    }

    private static String normalizeCategoryLookupKey(String raw) {
        return raw == null ? "" : raw.trim().toUpperCase(java.util.Locale.ROOT);
    }

    private OpoCategoryContext loadOpoCategoryContext(String versionNo, List<Map<String, Object>> rows) {
        Set<String> materials = collectMaterialNos(rows);
        Map<String, String> prevCategory = buildOpoPrevCategoryByMaterial(versionNo, materials);
        Map<String, OpoMasterCategoryRef> masterByMat = loadMaterialMasterForOpoCategory(versionNo);
        return new OpoCategoryContext(prevCategory, masterByMat,
                loadCategoryByMaterialGroupCode(), loadCategoryByMaterialGroupDescForOpo());
    }

    private Set<String> collectMaterialNos(List<Map<String, Object>> rows) {
        Set<String> materials = new LinkedHashSet<String>();
        if (rows == null) {
            return materials;
        }
        for (Map<String, Object> row : rows) {
            String mat = stringValue(row.get("MaterialNo")).trim();
            if (!mat.isEmpty()) {
                materials.add(mat);
            }
        }
        return materials;
    }

    private Map<String, String> buildOpoPrevCategoryByMaterial(String versionNo, Set<String> materials) {
        String prev = PvaInventoryRuleService.previousVersion(versionNo);
        if (prev == null || !tableExists("PVA_Opo") || materials == null || materials.isEmpty()) {
            return Collections.emptyMap();
        }
        List<Map<String, Object>> prevRows = queryOpoRowsByMaterials(prev, materials);
        if (prevRows.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, String> prevPrev = buildOpoPrevCategoryByMaterial(prev, materials);
        OpoCategoryContext bundle = new OpoCategoryContext(
                prevPrev,
                loadMaterialMasterForOpoCategory(prev),
                loadCategoryByMaterialGroupCode(),
                loadCategoryByMaterialGroupDescForOpo());
        Map<String, String> index = new HashMap<String, String>();
        for (Map<String, Object> row : prevRows) {
            if (stringValue(row.get("归属")).isEmpty()) {
                row.put("归属", stringValue(row.get("CompanyCode")));
            }
            applyOpoCategoryFields(row, bundle);
            String matKey = CellValues.partMatchKey(stringValue(row.get("MaterialNo")));
            String cat = stringValue(row.get("品类")).trim();
            if (!matKey.isEmpty() && !cat.isEmpty()) {
                index.put(matKey, cat);
            }
        }
        return index;
    }

    private List<Map<String, Object>> queryOpoRowsByMaterials(String version, Set<String> materials) {
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        List<String> mats = new ArrayList<String>(materials);
        int batch = 400;
        for (int i = 0; i < mats.size(); i += batch) {
            int end = Math.min(i + batch, mats.size());
            StringBuilder sql = new StringBuilder(
                    "SELECT MaterialNo, CompanyCode, MaterialGroup, Category FROM dbo.PVA_Opo WITH (NOLOCK) "
                            + "WHERE VersionNo = ? AND MaterialNo IN (");
            for (int j = i; j < end; j++) {
                if (j > i) {
                    sql.append(", ");
                }
                sql.append("?");
            }
            sql.append(")");
            List<Object> args = new ArrayList<Object>();
            args.add(version);
            for (int j = i; j < end; j++) {
                args.add(mats.get(j));
            }
            out.addAll(jdbcTemplate.queryForList(sql.toString(), args.toArray()));
        }
        return out;
    }

    private Map<String, OpoMasterCategoryRef> loadMaterialMasterForOpoCategory(String versionNo) {
        Map<String, OpoMasterCategoryRef> out = new HashMap<String, OpoMasterCategoryRef>();
        String ver = resolveMaterialMasterVersion(versionNo);
        if (ver == null) {
            return out;
        }
        String version = normalizeVersionNo(ver);
        if (version == null) {
            return out;
        }
        if (!tableExists("SAP_MAINMATERIAL")) {
            return out;
        }
        // 按版本整表索引（partMatchKey），避免 OPO 料号与主数据 MaterialNo 字面不一致时 IN 查不到
        RowCallbackHandler handler = rs -> putMaterialMasterForOpo(out, rs.getString("MaterialNo"),
                rs.getString("CategoryL3"), rs.getString("MaterialGroup1"), rs.getString("PurchaseGroup"));
        jdbcTemplate.query(
                "SELECT MaterialNo, CategoryL3, MaterialGroup1, PurchaseGroup "
                        + "FROM dbo.SAP_MAINMATERIAL WITH (NOLOCK) "
                        + "WHERE LTRIM(RTRIM(CONVERT(varchar(20), VersionNo))) = ?",
                new Object[]{version}, handler);
        return out;
    }

    private static void putMaterialMasterForOpo(Map<String, OpoMasterCategoryRef> out, String materialNo,
                                                String categoryL3, String materialGroup1, String purchaseGroup) {
        String raw = materialNo == null ? "" : materialNo.trim();
        if (raw.isEmpty()) {
            return;
        }
        String normalized = CellValues.normalizePartNo(raw);
        if (normalized.isEmpty()) {
            normalized = raw;
        }
        OpoMasterCategoryRef ref = new OpoMasterCategoryRef(categoryL3, materialGroup1, purchaseGroup);
        putMasterRefKey(out, CellValues.partMatchKey(normalized), ref);
        putMasterRefKey(out, CellValues.partMatchKeyKeepRevision(normalized), ref);
        putMasterRefKey(out, normalized.toUpperCase(java.util.Locale.ROOT), ref);
        putMasterRefKey(out, normalized, ref);
        putMasterRefKey(out, CellValues.partMatchKey(raw), ref);
        putMasterRefKey(out, raw.toUpperCase(java.util.Locale.ROOT), ref);
        putMasterRefKey(out, raw, ref);
    }

    private static void putMasterRefKey(Map<String, OpoMasterCategoryRef> out, String key,
                                        OpoMasterCategoryRef ref) {
        if (key == null || key.isEmpty() || ref == null) {
            return;
        }
        OpoMasterCategoryRef existing = out.get(key);
        if (existing == null) {
            out.put(key, ref);
            return;
        }
        if (existing.categoryL3.isEmpty() && !ref.categoryL3.isEmpty()) {
            out.put(key, ref);
        }
    }

    /** 物料主数据与 OPO/库存查询同月：查几月就用几月的 VersionNo，不回退最新版。 */
    private static String resolveMaterialMasterVersion(String versionNo) {
        if (versionNo == null || versionNo.trim().isEmpty()) {
            return null;
        }
        return versionNo.trim();
    }

    /** 品类维护表：仅 MaterialGroupCode → CategoryName；同编号多行保留第一条。 */
    private Map<String, String> loadCategoryByMaterialGroupCode() {
        Map<String, String> cached = cachedCategoryByGroupCode;
        if (cached != null) {
            return cached;
        }
        synchronized (this) {
            if (cachedCategoryByGroupCode != null) {
                return cachedCategoryByGroupCode;
            }
            Map<String, String> out = new LinkedHashMap<String, String>();
            if (tableExists("PVA_MaterialCategory")) {
                jdbcTemplate.query(
                        "SELECT LTRIM(RTRIM(MaterialGroupCode)) AS MaterialGroupCode, "
                                + "LTRIM(RTRIM(CategoryName)) AS CategoryName "
                                + "FROM dbo.PVA_MaterialCategory "
                                + "WHERE NULLIF(LTRIM(RTRIM(MaterialGroupCode)), N'') IS NOT NULL "
                                + "AND NULLIF(LTRIM(RTRIM(CategoryName)), N'') IS NOT NULL "
                                + "ORDER BY MaterialGroupCode, CategoryName",
                        rs -> {
                            String mg = stringValue(rs.getString("MaterialGroupCode")).trim();
                            String cat = stringValue(rs.getString("CategoryName")).trim();
                            if (mg.isEmpty() || cat.isEmpty()) {
                                return;
                            }
                            String key = normalizeCategoryLookupKey(mg);
                            if (!out.containsKey(key)) {
                                out.put(key, cat);
                            }
                        });
            }
            cachedCategoryByGroupCode = out;
            return out;
        }
    }

    /** 主数据三级品类 → 品类表 MaterialGroupDesc；同描述多行保留第一条。 */
    private Map<String, String> loadCategoryByMaterialGroupDescForOpo() {
        Map<String, String> cached = cachedCategoryByGroupDesc;
        if (cached != null) {
            return cached;
        }
        synchronized (this) {
            if (cachedCategoryByGroupDesc != null) {
                return cachedCategoryByGroupDesc;
            }
            Map<String, String> out = new LinkedHashMap<String, String>();
            if (tableExists("PVA_MaterialCategory")) {
                jdbcTemplate.query(
                        "SELECT LTRIM(RTRIM(MaterialGroupDesc)) AS MaterialGroupDesc, "
                                + "LTRIM(RTRIM(CategoryName)) AS CategoryName "
                                + "FROM dbo.PVA_MaterialCategory "
                                + "WHERE NULLIF(LTRIM(RTRIM(MaterialGroupDesc)), N'') IS NOT NULL "
                                + "AND NULLIF(LTRIM(RTRIM(CategoryName)), N'') IS NOT NULL "
                                + "ORDER BY MaterialGroupDesc, CategoryName",
                        rs -> {
                            String desc = stringValue(rs.getString("MaterialGroupDesc")).trim();
                            String cat = stringValue(rs.getString("CategoryName")).trim();
                            if (desc.isEmpty() || cat.isEmpty()) {
                                return;
                            }
                            String key = normalizeCategoryLookupKey(desc);
                            if (!out.containsKey(key)) {
                                out.put(key, cat);
                            }
                        });
            }
            cachedCategoryByGroupDesc = out;
            return out;
        }
    }

    private void applyMaterialCategoryReference(Map<String, Object> row,
                                                Map<String, MaterialFieldRef> categoryByField,
                                                Map<String, String> categoryDescByFieldCat) {
        String field = stringValue(row.get("MaterialField")).trim();
        if (!field.isEmpty() && categoryByField != null) {
            MaterialFieldRef ref = categoryByField.get(field);
            if (ref != null) {
                if (!ref.categoryName.isEmpty()) {
                    row.put("CategoryL1", ref.categoryName);
                    row.put("品类", ref.categoryName);
                }
                if (stringValue(row.get("MaterialGroupCode")).isEmpty() && !ref.materialGroupCode.isEmpty()) {
                    row.put("MaterialGroupCode", ref.materialGroupCode);
                }
                if (stringValue(row.get("MaterialGroupDesc")).isEmpty() && !ref.materialGroupDesc.isEmpty()) {
                    row.put("MaterialGroupDesc", ref.materialGroupDesc);
                }
            }
        }
        String matCategory = stringValue(row.get("MaterialCategory")).trim();
        String desc = "";
        if (!field.isEmpty() && !matCategory.isEmpty() && categoryDescByFieldCat != null) {
            desc = stringValue(categoryDescByFieldCat.get(field + "|" + matCategory)).trim();
        }
        if (desc.isEmpty()) {
            desc = stringValue(row.get("MaterialCategory2")).trim();
        }
        if (!desc.isEmpty()) {
            row.put("MaterialCategoryDesc", desc);
        }
    }

    private Map<String, MaterialFieldRef> loadCategoryByMaterialField() {
        Map<String, MaterialFieldRef> cached = cachedCategoryByField;
        if (cached != null) {
            return cached;
        }
        synchronized (this) {
            if (cachedCategoryByField != null) {
                return cachedCategoryByField;
            }
            Map<String, MaterialFieldRef> out = new LinkedHashMap<String, MaterialFieldRef>();
            if (!tableExists("PVA_MaterialCategory")) {
                cachedCategoryByField = out;
                return out;
            }
            try {
                jdbcTemplate.query(
                        "SELECT LTRIM(RTRIM(MaterialField)) AS MaterialField, "
                                + "LTRIM(RTRIM(CategoryName)) AS CategoryName, "
                                + "LTRIM(RTRIM(MaterialCategoryDesc)) AS MaterialCategoryDesc, "
                                + "LTRIM(RTRIM(MaterialGroupCode)) AS MaterialGroupCode, "
                                + "LTRIM(RTRIM(MaterialGroupDesc)) AS MaterialGroupDesc "
                                + "FROM dbo.PVA_MaterialCategory "
                                + "WHERE NULLIF(LTRIM(RTRIM(MaterialField)), N'') IS NOT NULL",
                        rs -> {
                            String field = stringValue(rs.getString("MaterialField")).trim();
                            if (field.isEmpty() || out.containsKey(field)) {
                                return;
                            }
                            out.put(field, new MaterialFieldRef(
                                    stringValue(rs.getString("CategoryName")).trim(),
                                    stringValue(rs.getString("MaterialCategoryDesc")).trim(),
                                    stringValue(rs.getString("MaterialGroupCode")).trim(),
                                    stringValue(rs.getString("MaterialGroupDesc")).trim()));
                        });
            } catch (Exception ignored) {
                // table may be mid-migration
            }
            cachedCategoryByField = out;
            return out;
        }
    }

    private Map<String, String> loadCategoryDescByFieldAndCategory() {
        Map<String, String> cached = cachedCategoryDescByFieldCat;
        if (cached != null) {
            return cached;
        }
        synchronized (this) {
            if (cachedCategoryDescByFieldCat != null) {
                return cachedCategoryDescByFieldCat;
            }
            Map<String, String> out = new LinkedHashMap<String, String>();
            if (!tableExists("PVA_MaterialCategory")) {
                cachedCategoryDescByFieldCat = out;
                return out;
            }
            try {
                jdbcTemplate.query(
                        "SELECT LTRIM(RTRIM(MaterialField)) AS MaterialField, "
                                + "LTRIM(RTRIM(MaterialCategory)) AS MaterialCategory, "
                                + "LTRIM(RTRIM(MaterialCategoryDesc)) AS MaterialCategoryDesc "
                                + "FROM dbo.PVA_MaterialCategory "
                                + "WHERE NULLIF(LTRIM(RTRIM(MaterialField)), N'') IS NOT NULL "
                                + "AND NULLIF(LTRIM(RTRIM(MaterialCategory)), N'') IS NOT NULL "
                                + "AND NULLIF(LTRIM(RTRIM(MaterialCategoryDesc)), N'') IS NOT NULL",
                        rs -> {
                            String field = stringValue(rs.getString("MaterialField")).trim();
                            String category = stringValue(rs.getString("MaterialCategory")).trim();
                            String desc = stringValue(rs.getString("MaterialCategoryDesc")).trim();
                            if (!field.isEmpty() && !category.isEmpty() && !desc.isEmpty()) {
                                out.putIfAbsent(field + "|" + category, desc);
                            }
                        });
            } catch (Exception ignored) {
                // table may be mid-migration
            }
            cachedCategoryDescByFieldCat = out;
            return out;
        }
    }

    private Map<String, String> loadOwnershipByPlantWarehouse() {
        Map<String, String> cached = cachedOwnershipByPlantWh;
        if (cached != null) {
            return cached;
        }
        synchronized (this) {
            if (cachedOwnershipByPlantWh != null) {
                return cachedOwnershipByPlantWh;
            }
            Map<String, String> out = new LinkedHashMap<String, String>();
            if (!tableExists("PVA_PlantWarehouse")) {
                cachedOwnershipByPlantWh = out;
                return out;
            }
            try {
                jdbcTemplate.query(
                        "SELECT LTRIM(RTRIM(Plant)) AS Plant, "
                                + "LTRIM(RTRIM(StorageLocation)) AS StorageLocation, "
                                + "LTRIM(RTRIM(Ownership)) AS Ownership "
                                + "FROM dbo.PVA_PlantWarehouse",
                        rs -> {
                            String key = plantWarehouseKey(
                                    stringValue(rs.getString("Plant")),
                                    stringValue(rs.getString("StorageLocation")));
                            String ownership = stringValue(rs.getString("Ownership")).trim();
                            if (!key.isEmpty() && !ownership.isEmpty()) {
                                out.put(key, ownership);
                            }
                        });
            } catch (Exception ignored) {
                // table may not exist yet
            }
            cachedOwnershipByPlantWh = out;
            return out;
        }
    }

    /** 归属仅按基准表「工厂 + 仓库」联合匹配，不按工厂单独兜底。 */
    private String resolvePlantOwnership(String plant, String warehouse, Map<String, String> ownershipByPlantWh) {
        String key = plantWarehouseKey(plant, warehouse);
        if (key.isEmpty() || ownershipByPlantWh == null) {
            return "";
        }
        String hit = ownershipByPlantWh.get(key);
        return hit == null ? "" : hit;
    }

    private static String plantWarehouseKey(String plant, String warehouse) {
        String p = plant == null ? "" : plant.trim();
        String w = warehouse == null ? "" : warehouse.trim();
        if (p.isEmpty() || w.isEmpty()) {
            return "";
        }
        return p + "|" + w;
    }

    private static String plantCity(Object plant) {
        String code = plant == null ? "" : String.valueOf(plant).trim();
        if ("1000".equals(code) || "2000".equals(code)) {
            return "苏州";
        }
        if ("5000".equals(code)) {
            return "泰国";
        }
        return code;
    }

    private static BigDecimal decimalValue(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof BigDecimal) {
            return (BigDecimal) value;
        }
        if (value instanceof Number) {
            return BigDecimal.valueOf(((Number) value).doubleValue());
        }
        String text = String.valueOf(value).trim().replace(",", "");
        if (text.isEmpty()) {
            return null;
        }
        try {
            return new BigDecimal(text);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /** OPO 是否策略：与 Excel `=IF(LEFT(采购订单,2)="73","是","否")` 一致。 */
    private static String opoStrategyFlag(String purchaseOrder) {
        if (purchaseOrder == null || purchaseOrder.length() < 2) {
            return "否";
        }
        return "73".equals(purchaseOrder.substring(0, 2)) ? "是" : "否";
    }

    /** 最终版 OPO：价值-本月 = 未清数量 × 净价 × 本位币汇率（汇率空或 0 按 1）。 */
    private void applyOpoValue(Map<String, Object> row) {
        BigDecimal net = nvlDecimal(decimalValue(row.get("NetPrice")));
        BigDecimal rate = decimalValue(row.get("LocalCurrencyRate"));
        if (rate == null || rate.compareTo(BigDecimal.ZERO) == 0) {
            rate = BigDecimal.ONE;
        }
        BigDecimal qty = nvlDecimal(decimalValue(row.get("OpenQty")));
        row.put("单价", net.multiply(rate));
        row.put("价值-本月", qty.multiply(net).multiply(rate));
    }

    private static BigDecimal nvlDecimal(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static BigDecimal multiply(BigDecimal a, BigDecimal b) {
        if (a == null || b == null) {
            return null;
        }
        return a.multiply(b);
    }

    private static BigDecimal divide(BigDecimal a, BigDecimal b) {
        if (a == null || b == null || b.compareTo(BigDecimal.ZERO) == 0) {
            return null;
        }
        return a.divide(b, 10, BigDecimal.ROUND_HALF_UP);
    }

    private static BigDecimal sumDecimals(Map<String, Object> row, String... keys) {
        BigDecimal sum = BigDecimal.ZERO;
        boolean any = false;
        for (String key : keys) {
            BigDecimal value = decimalValue(row.get(key));
            if (value != null) {
                sum = sum.add(value);
                any = true;
            }
        }
        return any ? sum : null;
    }

    private Map<String, String> findPrProjects(List<String> partNos) {
        if (partNos.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<String, String> result = new HashMap<String, String>();
        for (int start = 0; start < partNos.size(); start += 800) {
            List<String> batch = partNos.subList(start, Math.min(start + 800, partNos.size()));
            StringBuilder placeholders = new StringBuilder();
            for (int i = 0; i < batch.size(); i++) {
                if (i > 0) {
                    placeholders.append(',');
                }
                placeholders.append('?');
            }
            String sql = "SELECT MaterialNo, ProjectName FROM dbo.PVA_Pr "
                    + "WHERE MaterialNo IN (" + placeholders + ") "
                    + "AND ProjectName IS NOT NULL AND LTRIM(RTRIM(ProjectName)) <> '' "
                    + "ORDER BY OrderTime DESC";
            jdbcTemplate.query(sql, batch.toArray(), rs -> {
                String materialNo = rs.getString("MaterialNo");
                if (materialNo != null && !result.containsKey(materialNo)) {
                    result.put(materialNo, rs.getString("ProjectName"));
                }
            });
        }
        return result;
    }

    private String weekLabel(Object uploadTime) {
        LocalDate date;
        if (uploadTime instanceof Timestamp) {
            date = ((Timestamp) uploadTime).toLocalDateTime().toLocalDate();
        } else if (uploadTime instanceof java.sql.Date) {
            date = ((java.sql.Date) uploadTime).toLocalDate();
        } else {
            date = LocalDate.now();
        }
        return WeekFields.ISO.weekOfWeekBasedYear().getFrom(date) + "W";
    }

    private ReportSpec require(String key) {
        for (ReportSpec spec : REPORTS) {
            if (spec.key.equals(key)) {
                return spec;
            }
        }
        throw new IllegalArgumentException("未知报表: " + key);
    }

    private static final class ColGroupDef {
        final String parent;
        final List<String> children;
        final boolean collapsed;

        ColGroupDef(String parent, List<String> children, boolean collapsed) {
            this.parent = parent;
            this.children = children;
            this.collapsed = collapsed;
        }
    }

    private static final class ExportColGroup {
        final String label;
        final boolean grouped;
        final boolean collapsed;
        final List<String> columns;

        ExportColGroup(String label, boolean grouped, boolean collapsed, List<String> columns) {
            this.label = label;
            this.grouped = grouped;
            this.collapsed = collapsed;
            this.columns = columns;
        }
    }

    public static class ReportData {
        public final String reportKey;
        public final String label;
        public final List<String> columns;
        public final List<Map<String, Object>> rows;
        public final List<ReportBlock> blocks;
        public final List<String> filterFields;

        ReportData(String reportKey, String label, List<String> columns, List<Map<String, Object>> rows) {
            this(reportKey, label, columns, rows, Collections.<String>emptyList());
        }

        ReportData(String reportKey, String label, List<String> columns, List<Map<String, Object>> rows,
                   List<String> filterFields) {
            this.reportKey = reportKey;
            this.label = label;
            this.columns = columns;
            this.rows = rows;
            this.blocks = Collections.emptyList();
            this.filterFields = filterFields;
        }

        ReportData(String reportKey, String label, List<ReportBlock> blocks) {
            this.reportKey = reportKey;
            this.label = label;
            this.columns = Collections.emptyList();
            this.rows = Collections.emptyList();
            this.blocks = blocks;
            this.filterFields = Collections.emptyList();
        }
    }

    public static class ReportBlock {
        public final String name;
        public final List<String> filterFields;
        public final List<String> columns;
        public final String valueName;
        public final String quantityName;
        public final List<Map<String, Object>> rows;

        ReportBlock(String name, List<String> filterFields, List<String> columns,
                    String valueName, String quantityName, List<Map<String, Object>> rows) {
            this.name = name;
            this.filterFields = filterFields;
            this.columns = columns;
            this.valueName = valueName;
            this.quantityName = quantityName;
            this.rows = rows;
        }
    }

    private static class PivotBlockSpec {
        final String name;
        final List<String> filters;
        final List<String> rows;
        final String valueName;
        final String quantityName;

        PivotBlockSpec(String name, List<String> filters, List<String> rows,
                       String valueName, String quantityName) {
            this.name = name;
            this.filters = filters;
            this.rows = rows;
            this.valueName = valueName;
            this.quantityName = quantityName;
        }
    }

    private static class ReportSpec {
        final String key;
        final String label;
        final String tableName;
        final boolean versioned;
        final String querySql;

        ReportSpec(String key, String label, String tableName, boolean versioned, String querySql) {
            this.key = key;
            this.label = label;
            this.tableName = tableName;
            this.versioned = versioned;
            this.querySql = querySql;
        }
    }

    private static class LocalizedTable {
        final List<String> columns;
        final List<Map<String, Object>> rows;

        LocalizedTable(List<String> columns, List<Map<String, Object>> rows) {
            this.columns = columns;
            this.rows = rows;
        }
    }

    /** 同包单测入口（「二、数据输出」回归）。 */
    static boolean isDoWipSummaryRowForTest(Map<String, Object> row) {
        return isDoWipSummaryRow(row);
    }

    static String normalizeWipPlantForTest(String raw) {
        return normalizeWipPlant(raw);
    }

    static boolean exportKeepZeroForTest(String header, String dbColumn) {
        return exportKeepZero(header, dbColumn);
    }

    static boolean isAmountOrQtyColumnForTest(String header, String dbColumn) {
        return isAmountOrQtyColumn(header, dbColumn);
    }

    static void coerceDoWipDecimalForTest(Map<String, Object> row, String dbKey, String displayKey) {
        coerceDoWipDecimal(row, dbKey, displayKey);
    }
}
