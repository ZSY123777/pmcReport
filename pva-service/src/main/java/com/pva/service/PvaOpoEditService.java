package com.pva.service;

import com.pva.PvaMcScope;
import com.pva.excel.PvaOpoImportExcelParser;
import com.pva.excel.PvaStockKind;
import com.pva.feishu.PvaInventoryMcNotifyDebouncer;
import com.pva.feishu.PvaInventoryProjectNotifyService;
import com.pva.util.PvaDateTimes;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

@Service
public class PvaOpoEditService {

    private static final char KEY_SEP = '\u001E';
    private static final long PROJECT_LOOKUP_CACHE_MS = 60_000L;

    private static final String[][] EDITABLE = {
            {"ProjectName", "项目"},
            {"CancelFlag", "是否取消"},
            {"McRemark", "备注"},
            {"PurchaseReply", "采购回复"}
    };

    public static Set<String> editableExportHeaders() {
        Set<String> headers = new LinkedHashSet<String>();
        for (String[] pair : EDITABLE) {
            headers.add(pair[1]);
        }
        headers.add("是否取消 (MC选序列)");
        headers.add("备注（MC手动填写备注）");
        return headers;
    }

    public static Set<String> opoEditExportExcludedHeaders() {
        return new LinkedHashSet<String>(Arrays.asList(
                "辅助列", "匹配项目号", "项目来源", "UploadTime", "VersionNo", "AuxKeyB", "AuxKeyC"
        ));
    }

    private static final String[][] DISPLAY = {
            {"CompanyCode", "公司代码", "false"},
            {"PurchaseOrder", "采购订单", "false"},
            {"ItemNo", "行项目号", "false"},
            {"MaterialNo", "物料号", "false"},
            {"MaterialDesc", "物料描述", "false"},
            {"MaterialCategory", "物料分类", "false"},
            {"OpenQty", "未清数量", "false"},
            {"LocalCurrencyTotalAmt", "本位币总额", "false"},
            {"ProjectNo", "项目号", "false"},
            {"ProjectName", "项目", "true"},
            {"CancelFlag", "是否取消", "true"},
            {"McRemark", "备注", "true"},
            {"PurchaseReply", "采购回复", "true"},
            {"Pm", "PM", "false"},
            {"Mc", "MC", "false"},
            {"Pc", "PC", "false"},
            {"LastSubmitUser", "提交人", "false"},
            {"LastSubmitTime", "提交时间", "false"},
            {"UpdatedFlag", "是否已完成更新", "false"}
    };

    private final JdbcTemplate jdbcTemplate;
    private volatile Map<String, String[]> cachedProjectListLookup;
    private volatile long cachedProjectListLookupAt;
    private final PvaViewAllService viewAllService;
    private final PvaReportService reportService;
    private final PvaImportService importService;
    private final PvaOpoXlsmExporter xlsmExporter;
    private final PvaInventoryProjectNotifyService projectNotifyService;
    private final PvaInventoryMcNotifyDebouncer mcNotifyDebouncer;

    public PvaOpoEditService(@Qualifier("jdbcTemplate") JdbcTemplate jdbcTemplate,
                             PvaViewAllService viewAllService,
                             PvaReportService reportService,
                             PvaImportService importService,
                             PvaOpoXlsmExporter xlsmExporter,
                             PvaInventoryProjectNotifyService projectNotifyService,
                             PvaInventoryMcNotifyDebouncer mcNotifyDebouncer) {
        this.jdbcTemplate = jdbcTemplate;
        this.viewAllService = viewAllService;
        this.reportService = reportService;
        this.importService = importService;
        this.xlsmExporter = xlsmExporter;
        this.projectNotifyService = projectNotifyService;
        this.mcNotifyDebouncer = mcNotifyDebouncer;
        ensureMcColumns();
    }

    private void ensureMcColumns() {
        try {
            jdbcTemplate.execute(
                    "IF COL_LENGTH(N'dbo.PVA_Opo', N'CancelFlag') IS NULL "
                            + "ALTER TABLE dbo.PVA_Opo ADD CancelFlag NVARCHAR(50) NULL");
            jdbcTemplate.execute(
                    "IF COL_LENGTH(N'dbo.PVA_Opo', N'McRemark') IS NULL "
                            + "ALTER TABLE dbo.PVA_Opo ADD McRemark NVARCHAR(500) NULL");
            jdbcTemplate.execute(
                    "IF COL_LENGTH(N'dbo.PVA_Opo', N'PurchaseReply') IS NULL "
                            + "ALTER TABLE dbo.PVA_Opo ADD PurchaseReply NVARCHAR(500) NULL");
            jdbcTemplate.execute(
                    "IF COL_LENGTH(N'dbo.PVA_Opo', N'LastSubmitUser') IS NULL "
                            + "ALTER TABLE dbo.PVA_Opo ADD LastSubmitUser NVARCHAR(80) NULL");
            jdbcTemplate.execute(
                    "IF COL_LENGTH(N'dbo.PVA_Opo', N'LastSubmitTime') IS NULL "
                            + "ALTER TABLE dbo.PVA_Opo ADD LastSubmitTime DATETIME NULL");
            jdbcTemplate.execute(
                    "IF COL_LENGTH(N'dbo.PVA_Opo', N'UpdatedFlag') IS NULL "
                            + "ALTER TABLE dbo.PVA_Opo ADD UpdatedFlag NVARCHAR(10) NULL");
            jdbcTemplate.execute(
                    "IF OBJECT_ID(N'dbo.PVA_OpoExportStamp', N'U') IS NULL "
                            + "CREATE TABLE dbo.PVA_OpoExportStamp ("
                            + "VersionNo CHAR(6) NOT NULL, Mc NVARCHAR(80) NOT NULL, "
                            + "CompanyCode NVARCHAR(20) NOT NULL, PurchaseOrder NVARCHAR(20) NOT NULL, "
                            + "ItemNo NVARCHAR(20) NOT NULL, MaterialNo NVARCHAR(50) NOT NULL, "
                            + "CONSTRAINT PK_PVA_OpoExportStamp PRIMARY KEY ("
                            + "VersionNo, Mc, CompanyCode, PurchaseOrder, ItemNo, MaterialNo))");
        } catch (Exception ignored) {
            // 无 DDL 权限时依赖 DBA 执行 PVA_OpoMcEdit.sql
        }
    }

    public boolean isEditableVersion(String versionNo) {
        return normalizeVersion(versionNo).equals(importService.currentMonthVersion());
    }

    public Map<String, Object> list(String viewer, String versionNo) {
        String version = normalizeVersion(versionNo);
        String restrictMc = viewAllService.inventoryEditRestrictMc(viewer);
        boolean canEdit = viewAllService.canEditInventoryData(viewer) && isEditableVersion(version);
        if (restrictMc != null && restrictMc.isEmpty()) {
            Map<String, Object> empty = baseMeta(viewer, version, restrictMc, canEdit);
            empty.put("columns", buildColumns(canEdit));
            empty.put("rows", new ArrayList<Map<String, Object>>());
            return empty;
        }
        List<Map<String, Object>> rows = reportService.queryOpoEditRows(viewer, version, false);
        List<Map<String, Object>> displayRows = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = mapDisplayRow(row);
            item.put("_rowKey", buildRowKey(
                    text(item.get("CompanyCode")),
                    text(item.get("PurchaseOrder")),
                    text(item.get("ItemNo")),
                    text(item.get("MaterialNo"))));
            displayRows.add(item);
        }
        Map<String, Object> out = baseMeta(viewer, version, restrictMc, canEdit);
        out.put("columns", buildColumns(canEdit));
        out.put("rows", displayRows);
        out.put("foreignSubmitCount", Integer.valueOf(countForeignSubmit(displayRows)));
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> update(String viewer, String versionNo, String rowKey, Map<String, Object> fields) {
        String version = normalizeVersion(versionNo);
        assertCanEdit(viewer);
        assertEditableVersion(version);
        Identity id = parseRowKey(rowKey);
        assertRowAllowed(viewer, version, id);

        Map<String, String> editable = normalizeEditable(fields);
        if (editable.isEmpty()) {
            throw new IllegalArgumentException("没有可更新的字段");
        }
        assertCancelFlagValues(editable);
        assertSubmitProjectName(editable);

        String projectName = editable.get("ProjectName");
        String projectNo = null;
        boolean projectChanged = false;
        String oldMc = "";
        String oldPc = "";
        if (editable.containsKey("ProjectName")) {
            String[] resolved = resolveProject("", projectName == null ? "" : projectName);
            projectName = resolved[0];
            projectNo = resolved[1];
            String dbName = id.projectName == null ? "" : id.projectName;
            String dbNo = id.projectNo == null ? "" : id.projectNo;
            if (valuesDiffer(projectName, dbName)
                    || valuesDiffer(projectNo == null ? "" : projectNo, dbNo)) {
                projectChanged = true;
                Map<String, String> oldProject = loadProjectInfo(id.projectNo, id.projectName);
                oldMc = text(oldProject.get("mc"));
                oldPc = text(oldProject.get("pc"));
                editable.put("ProjectName", projectName);
            } else {
                editable.remove("ProjectName");
            }
        }

        List<String> sets = new ArrayList<String>();
        List<Object> args = new ArrayList<Object>();
        if (editable.containsKey("ProjectName")) {
            sets.add("ProjectName = ?");
            args.add(projectName);
            sets.add("ProjectNo = ?");
            args.add(projectNo == null ? "" : projectNo);
            sets.add("ProjectManual = 1");
        }
        if (editable.containsKey("CancelFlag")) {
            sets.add("CancelFlag = ?");
            args.add(editable.get("CancelFlag"));
        }
        if (editable.containsKey("McRemark")) {
            sets.add("McRemark = ?");
            args.add(editable.get("McRemark"));
        }
        if (editable.containsKey("PurchaseReply")) {
            sets.add("PurchaseReply = ?");
            args.add(editable.get("PurchaseReply"));
        }
        appendSubmitAudit(sets, args, viewer);

        args.add(version);
        args.add(id.companyCode);
        args.add(id.purchaseOrder);
        args.add(id.itemNo);
        args.add(id.materialNo);

        int n = jdbcTemplate.update(
                "UPDATE dbo.PVA_Opo SET " + String.join(", ", sets)
                        + " WHERE LTRIM(RTRIM(CONVERT(varchar(20), VersionNo))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(CompanyCode, N''))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(PurchaseOrder, N''))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(ItemNo, N''))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(MaterialNo, N''))) = ?",
                args.toArray());
        if (n <= 0) {
            throw new IllegalArgumentException("找不到可更新的 OPO 行");
        }
        if (projectChanged) {
            Map<String, String> info = loadProjectInfo(projectNo, projectName);
            Map<String, Object> kindRow = loadOpoRowForKind(version, id);
            PvaInventoryProjectNotifyService.McTransferItem item = new PvaInventoryProjectNotifyService.McTransferItem();
            item.submitUser = viewer == null ? "" : viewer.trim();
            item.materialNo = id.materialNo;
            item.projectNo = info.get("projectNo");
            item.projectName = info.get("projectName");
            item.oldPc = oldPc;
            item.pc = info.get("pc");
            item.oldMc = oldMc;
            item.newMc = text(info.get("mc"));
            item.stockKind = PvaStockKind.opoNotifyCategory(projectName, kindRow);
            item.opo = true;
            mcNotifyDebouncer.flushNow(item.submitUser, java.util.Collections.singletonList(item));
        }
        reportService.clearFactsCacheForVersion(version);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("updated", Integer.valueOf(n));
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importExportJsonRows(String viewer, String versionNo, List<Map<String, Object>> rows) {
        Map<String, Object> out = importJsonRows(viewer, versionNo, rows);
        Object updatedObj = out.get("updated");
        if (updatedObj instanceof Number && ((Number) updatedObj).intValue() > 0) {
            reportService.clearFactsCacheForVersion(normalizeVersion(versionNo));
        }
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importJsonRows(String viewer, String versionNo, List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty()) {
            throw new IllegalArgumentException("没有可导入的数据");
        }
        String version = normalizeVersion(versionNo);
        assertCanEdit(viewer);
        assertEditableVersion(version);
        preflightWebSubmitProjectNames(rows);
        Map<String, Identity> allowed = scopedIdentities(viewer, version);
        int matched = 0;
        int updated = 0;
        int skipped = 0;
        List<String> errors = new ArrayList<String>();
        List<Identity> submitStampRows = new ArrayList<Identity>();
        List<PvaInventoryProjectNotifyService.McTransferItem> transfers = new ArrayList<>();
        List<Map<String, Object>> pendingMacro = new ArrayList<Map<String, Object>>();
        for (int i = 0; i < rows.size(); i++) {
            Map<String, Object> raw = rows.get(i);
            Map<String, String> parsed = new LinkedHashMap<String, String>();
            if (raw != null) {
                for (Map.Entry<String, Object> e : raw.entrySet()) {
                    parsed.put(e.getKey(), text(e.getValue()));
                }
            }
            Identity id = matchImportIdentity(allowed, parsed);
            if (id == null) {
                skipped++;
                continue;
            }
            if (!isExportStamped(viewer, version, id)) {
                errors.add("第 " + (i + 1) + " 行: 未在导出白名单内，请重新导出后再提交");
                continue;
            }
            matched++;
            Map<String, Object> fields = collectMacroImportFields(parsed);
            if (fields.isEmpty()) {
                continue;
            }
            Map<String, Object> pending = new LinkedHashMap<String, Object>();
            pending.put("index", Integer.valueOf(i));
            pending.put("id", id);
            pending.put("fields", fields);
            pendingMacro.add(pending);
        }
        mergeOpoMacroExportDisplayGaps(version, pendingMacro);
        for (Map<String, Object> pending : pendingMacro) {
            int i = ((Integer) pending.get("index")).intValue();
            Identity id = (Identity) pending.get("id");
            @SuppressWarnings("unchecked")
            Map<String, Object> fields = (Map<String, Object>) pending.get("fields");
            submitStampRows.add(id);
            try {
                applyImportRowUpdate(viewer, version, id, fields, transfers, "", false, true);
                updated++;
            } catch (Exception ex) {
                errors.add("第 " + (i + 1) + " 行: " + ex.getMessage());
            }
        }
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException(String.join("\n", errors));
        }
        int submitted = stampSubmitRows(viewer, version, submitStampRows);
        if (!transfers.isEmpty()) {
            mcNotifyDebouncer.enqueue(viewer, version, viewer, transfers);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("matched", Integer.valueOf(matched));
        out.put("updated", Integer.valueOf(updated));
        out.put("skipped", Integer.valueOf(skipped));
        out.put("submitted", Integer.valueOf(submitted));
        return out;
    }

    public Map<String, Object> importExcel(String viewer, String versionNo, MultipartFile file) throws Exception {
        try (InputStream in = file.getInputStream()) {
            List<Map<String, String>> rows = PvaOpoImportExcelParser.parseRows(in);
            List<Map<String, Object>> payload = new ArrayList<Map<String, Object>>();
            for (Map<String, String> row : rows) {
                payload.add(new LinkedHashMap<String, Object>(row));
            }
            return importJsonRowsWeb(viewer, versionNo, payload);
        }
    }

    private Map<String, Object> importJsonRowsWeb(String viewer, String versionNo, List<Map<String, Object>> rows) {
        String version = normalizeVersion(versionNo);
        assertCanEdit(viewer);
        assertEditableVersion(version);
        preflightWebSubmitProjectNames(rows);
        Map<String, Identity> allowed = scopedIdentities(viewer, version);
        int matched = 0;
        int updated = 0;
        int skipped = 0;
        List<String> errors = new ArrayList<String>();
        List<Identity> submitStampRows = new ArrayList<Identity>();
        List<PvaInventoryProjectNotifyService.McTransferItem> transfers = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            Map<String, Object> raw = rows.get(i);
            Map<String, String> parsed = new LinkedHashMap<String, String>();
            if (raw != null) {
                for (Map.Entry<String, Object> e : raw.entrySet()) {
                    parsed.put(e.getKey(), text(e.getValue()));
                }
            }
            Identity id = matchImportIdentity(allowed, parsed);
            if (id == null) {
                skipped++;
                continue;
            }
            matched++;
            Map<String, Object> fields = collectActualFields(parsed);
            if (fields.isEmpty()) {
                skipped++;
                continue;
            }
            boolean changedVsExport = opoChangedVsExport(parsed, id);
            if (changedVsExport || hasPersistedActual(fields)) {
                submitStampRows.add(id);
            }
            try {
                applyImportRowUpdate(viewer, version, id, fields, transfers, snapValue(parsed, "ProjectName"),
                        "1".equals(parsed.get("__hasSnap")));
                if (changedVsExport) {
                    updated++;
                }
            } catch (Exception ex) {
                errors.add("第 " + (i + 2) + " 行: " + ex.getMessage());
            }
        }
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException(String.join("\n", errors));
        }
        int submitted = stampSubmitRows(viewer, version, submitStampRows);
        if (!transfers.isEmpty()) {
            mcNotifyDebouncer.flushNow(viewer, transfers);
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("matched", Integer.valueOf(matched));
        out.put("updated", Integer.valueOf(updated));
        out.put("skipped", Integer.valueOf(skipped));
        out.put("submitted", Integer.valueOf(submitted));
        return out;
    }

    public byte[] exportExcel(String viewer, String versionNo) throws Exception {
        return exportExcel(viewer, versionNo, null, null);
    }

    public byte[] exportExcel(String viewer, String versionNo, List<String> rowKeys) throws Exception {
        return exportExcel(viewer, versionNo, rowKeys, null);
    }

    public byte[] exportExcel(String viewer, String versionNo, List<String> rowKeys, String fvAuthToken) throws Exception {
        String version = normalizeVersion(versionNo);
        List<Map<String, Object>> rows = reportService.queryOpoEditRows(viewer, version, false);
        rows = filterExportRows(rows, rowKeys);
        boolean includeSubmit = isEditableVersion(version);
        if (includeSubmit) {
            recordExportStamps(viewer, version, rows);
        }
        return xlsmExporter.export(viewer, version, rows, includeSubmit, fvAuthToken);
    }

    private List<Map<String, Object>> filterExportRows(List<Map<String, Object>> rows, List<String> rowKeys) {
        if (rows == null || rows.isEmpty() || rowKeys == null || rowKeys.isEmpty()) {
            return rows;
        }
        Set<String> allow = new LinkedHashSet<String>();
        for (String key : rowKeys) {
            if (key != null && !key.trim().isEmpty()) {
                allow.add(key.trim());
            }
        }
        if (allow.isEmpty()) {
            return rows;
        }
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : rows) {
            Identity id = identityFromRow(row);
            if (allow.contains(id.rowKey)) {
                out.add(row);
            }
        }
        return out;
    }

    private void applyImportRowUpdate(String viewer, String version, Identity id, Map<String, Object> fields,
                                      List<PvaInventoryProjectNotifyService.McTransferItem> transfersOut) {
        applyImportRowUpdate(viewer, version, id, fields, transfersOut, "", false, true);
    }

    private void applyImportRowUpdate(String viewer, String version, Identity id, Map<String, Object> fields,
                                      List<PvaInventoryProjectNotifyService.McTransferItem> transfersOut,
                                      String snapProject, boolean hasSnap) {
        applyImportRowUpdate(viewer, version, id, fields, transfersOut, snapProject, hasSnap, true);
    }

    private void applyImportRowUpdate(String viewer, String version, Identity id, Map<String, Object> fields,
                                      List<PvaInventoryProjectNotifyService.McTransferItem> transfersOut,
                                      String snapProject, boolean hasSnap,
                                      boolean enforceProjectListCheck) {
        Map<String, String> editable = normalizeEditable(fields);
        assertCancelFlagValues(editable);
        if (enforceProjectListCheck) {
            assertSubmitProjectName(editable);
        }
        if (editable.isEmpty()) {
            return;
        }
        String projectName = editable.get("ProjectName");
        String fileProject = projectName == null ? "" : projectName;
        String projectNo = null;
        boolean projectChanged = false;
        String oldMc = "";
        String oldPc = "";
        if (editable.containsKey("ProjectName")) {
            String[] resolved = resolveProject("", projectName == null ? "" : projectName);
            projectName = resolved[0];
            projectNo = resolved[1];
            String dbName = id.projectName == null ? "" : id.projectName;
            String dbNo = id.projectNo == null ? "" : id.projectNo;
            if (valuesDiffer(projectName, dbName) || valuesDiffer(projectNo == null ? "" : projectNo, dbNo)) {
                projectChanged = true;
                Map<String, String> oldProject = loadProjectInfo(id.projectNo, id.projectName);
                oldMc = text(oldProject.get("mc"));
                oldPc = text(oldProject.get("pc"));
                editable.put("ProjectName", projectName);
            } else {
                editable.remove("ProjectName");
            }
        }
        if (editable.isEmpty()) {
            return;
        }
        List<String> sets = new ArrayList<String>();
        List<Object> args = new ArrayList<Object>();
        if (editable.containsKey("ProjectName")) {
            sets.add("ProjectName = ?");
            args.add(projectName);
            sets.add("ProjectNo = ?");
            args.add(projectNo == null ? "" : projectNo);
            sets.add("ProjectManual = 1");
        }
        if (editable.containsKey("CancelFlag")) {
            sets.add("CancelFlag = ?");
            args.add(editable.get("CancelFlag"));
        }
        if (editable.containsKey("McRemark")) {
            sets.add("McRemark = ?");
            args.add(editable.get("McRemark"));
        }
        if (editable.containsKey("PurchaseReply")) {
            sets.add("PurchaseReply = ?");
            args.add(editable.get("PurchaseReply"));
        }
        appendSubmitAudit(sets, args, viewer);
        args.add(version);
        args.add(id.companyCode);
        args.add(id.purchaseOrder);
        args.add(id.itemNo);
        args.add(id.materialNo);
        int n = jdbcTemplate.update(
                "UPDATE dbo.PVA_Opo SET " + String.join(", ", sets)
                        + " WHERE LTRIM(RTRIM(CONVERT(varchar(20), VersionNo))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(CompanyCode, N''))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(PurchaseOrder, N''))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(ItemNo, N''))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(MaterialNo, N''))) = ?",
                args.toArray());
        if (n <= 0) {
            throw new IllegalArgumentException("找不到可更新的 OPO 行");
        }
        boolean sameAsExportedProject = hasSnap && !valuesDiffer(fileProject, snapProject);
        if (projectChanged && !sameAsExportedProject && transfersOut != null) {
            Map<String, String> info = loadProjectInfo(projectNo, projectName);
            Map<String, Object> kindRow = loadOpoRowForKind(version, id);
            PvaInventoryProjectNotifyService.McTransferItem item = new PvaInventoryProjectNotifyService.McTransferItem();
            item.submitUser = viewer == null ? "" : viewer.trim();
            item.materialNo = id.materialNo;
            item.projectNo = info.get("projectNo");
            item.projectName = info.get("projectName");
            item.oldPc = oldPc;
            item.pc = info.get("pc");
            item.oldMc = oldMc;
            item.newMc = text(info.get("mc"));
            item.stockKind = PvaStockKind.opoNotifyCategory(projectName, kindRow);
            item.opo = true;
            transfersOut.add(item);
        }
    }

    private void preflightWebSubmitProjectNames(List<Map<String, Object>> rows) {
        if (rows == null || rows.isEmpty()) {
            return;
        }
        Map<String, String[]> lookup = loadProjectListLookupCached();
        List<String> errors = new ArrayList<String>();
        for (int i = 0; i < rows.size(); i++) {
            Map<String, Object> raw = rows.get(i);
            String material = text(raw == null ? null : raw.get("MaterialNo"));
            String name = text(first(raw, "ProjectName", "项目"));
            if (name.isEmpty()) {
                continue;
            }
            String err = PvaProjectListLookupUtil.validateKnownProjectName(name, lookup);
            if (err != null) {
                String rowLabel = material.isEmpty() ? ("第 " + (i + 2) + " 行") : ("物料号 " + material);
                errors.add(rowLabel + "：" + err);
            }
        }
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException(formatOpoSubmitValidationErrors(errors));
        }
    }

    private static String formatOpoSubmitValidationErrors(List<String> errors) {
        StringBuilder sb = new StringBuilder("提交校验失败：");
        int limit = Math.min(errors.size(), 8);
        for (int i = 0; i < limit; i++) {
            if (i > 0) {
                sb.append('\n');
            }
            sb.append(errors.get(i));
        }
        if (errors.size() > limit) {
            sb.append('\n').append("…共 ").append(errors.size()).append(" 条");
        }
        return sb.toString();
    }

    /** 网页「提交修改」：仅 payload 行落库并标 Y（不经导出白名单校验）。 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> submitModifiedRows(String viewer, String versionNo, List<Map<String, Object>> rows) {
        assertCanEdit(viewer);
        String version = normalizeVersion(versionNo);
        assertEditableVersion(version);
        if (rows == null || rows.isEmpty()) {
            throw new IllegalArgumentException("没有可提交的修改");
        }
        preflightWebSubmitProjectNames(rows);
        Map<String, Identity> allowed = scopedIdentities(viewer, version);
        int updated = 0;
        int skipped = 0;
        List<String> errors = new ArrayList<String>();
        List<PvaInventoryProjectNotifyService.McTransferItem> transfers =
                new ArrayList<PvaInventoryProjectNotifyService.McTransferItem>();
        for (int i = 0; i < rows.size(); i++) {
            Map<String, Object> raw = rows.get(i);
            Map<String, String> parsed = new LinkedHashMap<String, String>();
            if (raw != null) {
                for (Map.Entry<String, Object> e : raw.entrySet()) {
                    parsed.put(e.getKey(), text(e.getValue()));
                }
            }
            Identity id = matchImportIdentity(allowed, parsed);
            if (id == null) {
                errors.add("第 " + (i + 2) + " 行: 无法匹配 OPO 行");
                continue;
            }
            Map<String, Object> fields = collectChangedFields(parsed);
            if (fields.isEmpty()) {
                skipped++;
                continue;
            }
            try {
                applyImportRowUpdate(viewer, version, id, fields, transfers);
                updated++;
            } catch (Exception ex) {
                errors.add("第 " + (i + 2) + " 行: " + ex.getMessage());
            }
        }
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException(String.join("\n", errors));
        }
        if (!transfers.isEmpty()) {
            mcNotifyDebouncer.enqueue(viewer, version, viewer, transfers);
        }
        mcNotifyDebouncer.flushPending(viewer, version);
        reportService.clearFactsCacheForVersion(version);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("versionNo", version);
        out.put("updated", Integer.valueOf(updated));
        out.put("submitted", Integer.valueOf(updated));
        out.put("skipped", Integer.valueOf(skipped));
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> markAllSubmitted(String viewer, String versionNo, List<Map<String, Object>> rows) {
        assertCanEdit(viewer);
        String version = normalizeVersion(versionNo);
        assertEditableVersion(version);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        if (rows == null || rows.isEmpty()) {
            List<Identity> exported = identitiesFromExportStamp(viewer, version);
            if (exported.isEmpty()) {
                Map<String, Object> importOut = new LinkedHashMap<String, Object>();
                importOut.put("updated", Integer.valueOf(0));
                importOut.put("unchanged", Integer.valueOf(0));
                importOut.put("updatedRows", new ArrayList<String>());
                importOut.put("errors", new ArrayList<String>());
                out.put("import", importOut);
                List<Identity> targets = listScopedIdentities(viewer, version);
                String user = viewer == null ? "" : viewer.trim();
                int updated = 0;
                for (Identity id : targets) {
                    updated += jdbcTemplate.update(
                            "UPDATE dbo.PVA_Opo SET LastSubmitUser = ?, LastSubmitTime = GETDATE(), UpdatedFlag = N'Y' "
                                    + "WHERE LTRIM(RTRIM(CONVERT(varchar(20), VersionNo))) = ?"
                                    + " AND LTRIM(RTRIM(ISNULL(CompanyCode, N''))) = ?"
                                    + " AND LTRIM(RTRIM(ISNULL(PurchaseOrder, N''))) = ?"
                                    + " AND LTRIM(RTRIM(ISNULL(ItemNo, N''))) = ?"
                                    + " AND LTRIM(RTRIM(ISNULL(MaterialNo, N''))) = ?",
                            user.isEmpty() ? null : user, version,
                            id.companyCode, id.purchaseOrder, id.itemNo, id.materialNo);
                }
                reportService.clearFactsCacheForVersion(version);
                out.put("versionNo", version);
                out.put("updated", Integer.valueOf(updated));
                out.put("total", Integer.valueOf(targets.size()));
                return out;
            }
            int persistedDisplay = persistExportStampDisplayBeforeMark(viewer, version);
            int marked = stampSubmitRows(viewer, version, exported);
            reportService.clearFactsCacheForVersion(version);
            out.put("versionNo", version);
            out.put("updated", Integer.valueOf(marked));
            out.put("total", Integer.valueOf(exported.size()));
            if (persistedDisplay > 0) {
                out.put("persistedDisplay", Integer.valueOf(persistedDisplay));
            }
            return out;
        }
        preflightWebSubmitProjectNames(rows);
        out.put("import", importJsonRowsWeb(viewer, versionNo, rows));
        List<Identity> targets = listScopedIdentities(viewer, version);
        String user = viewer == null ? "" : viewer.trim();
        int updated = 0;
        for (Identity id : targets) {
            updated += jdbcTemplate.update(
                    "UPDATE dbo.PVA_Opo SET LastSubmitUser = ?, LastSubmitTime = GETDATE(), UpdatedFlag = N'Y' "
                            + "WHERE LTRIM(RTRIM(CONVERT(varchar(20), VersionNo))) = ?"
                            + " AND LTRIM(RTRIM(ISNULL(CompanyCode, N''))) = ?"
                            + " AND LTRIM(RTRIM(ISNULL(PurchaseOrder, N''))) = ?"
                            + " AND LTRIM(RTRIM(ISNULL(ItemNo, N''))) = ?"
                            + " AND LTRIM(RTRIM(ISNULL(MaterialNo, N''))) = ?",
                    user.isEmpty() ? null : user, version,
                    id.companyCode, id.purchaseOrder, id.itemNo, id.materialNo);
        }
        reportService.clearFactsCacheForVersion(version);
        out.put("versionNo", version);
        out.put("updated", Integer.valueOf(updated));
        out.put("total", Integer.valueOf(targets.size()));
        return out;
    }

    public static void sortForeignSubmitFirst(List<Map<String, Object>> rows) {
        if (rows == null || rows.size() < 2) {
            return;
        }
        rows.sort((a, b) -> {
            boolean fa = PvaInventoryEditService.isForeignSubmitRow(a);
            boolean fb = PvaInventoryEditService.isForeignSubmitRow(b);
            if (fa != fb) {
                return fa ? -1 : 1;
            }
            return text(a.get("MaterialNo")).compareToIgnoreCase(text(b.get("MaterialNo")));
        });
    }

    private List<Identity> listScopedIdentities(String viewer, String version) {
        List<Map<String, Object>> rows = reportService.queryOpoEditRows(viewer, version, false);
        List<Identity> targets = new ArrayList<Identity>();
        Set<String> seen = new HashSet<String>();
        for (Map<String, Object> row : rows) {
            Identity id = identityFromRow(row);
            if (seen.add(id.rowKey)) {
                targets.add(id);
            }
        }
        return targets;
    }

    private Map<String, Identity> scopedIdentities(String viewer, String version) {
        Map<String, Identity> allowed = new LinkedHashMap<String, Identity>();
        for (Identity id : listScopedIdentities(viewer, version)) {
            allowed.put(id.rowKey, id);
        }
        return allowed;
    }

    private void recordExportStamps(String viewer, String version, List<Map<String, Object>> rows) {
        String mc = viewer == null ? "" : viewer.trim();
        jdbcTemplate.update("DELETE FROM dbo.PVA_OpoExportStamp WHERE VersionNo = ? AND Mc = ?", version, mc);
        if (rows == null || rows.isEmpty()) {
            return;
        }
        final String sql = "INSERT INTO dbo.PVA_OpoExportStamp "
                + "(VersionNo, Mc, CompanyCode, PurchaseOrder, ItemNo, MaterialNo) VALUES (?, ?, ?, ?, ?, ?)";
        List<Object[]> batch = new ArrayList<Object[]>();
        Set<String> seen = new HashSet<String>();
        for (Map<String, Object> row : rows) {
            Identity id = identityFromRow(row);
            if (!seen.add(id.rowKey)) {
                continue;
            }
            batch.add(new Object[]{version, mc, id.companyCode, id.purchaseOrder, id.itemNo, id.materialNo});
        }
        if (!batch.isEmpty()) {
            jdbcTemplate.batchUpdate(sql, batch);
        }
    }

    private boolean isExportStamped(String viewer, String version, Identity id) {
        String mc = viewer == null ? "" : viewer.trim();
        Integer cnt = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM dbo.PVA_OpoExportStamp WHERE VersionNo = ? AND Mc = ? "
                        + "AND LTRIM(RTRIM(ISNULL(CompanyCode, N''))) = ? "
                        + "AND LTRIM(RTRIM(ISNULL(PurchaseOrder, N''))) = ? "
                        + "AND LTRIM(RTRIM(ISNULL(ItemNo, N''))) = ? "
                        + "AND LTRIM(RTRIM(ISNULL(MaterialNo, N''))) = ?",
                Integer.class,
                version, mc, id.companyCode, id.purchaseOrder, id.itemNo, id.materialNo);
        return cnt != null && cnt.intValue() > 0;
    }

    /** 只收 Excel 里实际填写的黄列；空值不覆盖，仍走原匹配。 */
    private Map<String, Object> collectActualFields(Map<String, String> parsed) {
        Map<String, Object> fields = collectChangedFields(parsed);
        fields.entrySet().removeIf(e -> text(e.getValue()).isEmpty());
        return fields;
    }

    private static boolean opoChangedVsExport(Map<String, String> parsed, Identity id) {
        if (!"1".equals(parsed.get("__hasSnap"))) {
            return true;
        }
        return valuesDiffer(firstParsed(parsed, "ProjectName", "项目"), snapValue(parsed, "ProjectName"))
                || valuesDiffer(normalizeCancelFlag(firstParsed(parsed, "CancelFlag", "是否取消", "是否取消 (MC选序列)")),
                normalizeCancelFlag(snapValue(parsed, "CancelFlag")))
                || valuesDiffer(firstParsed(parsed, "McRemark", "备注"), snapValue(parsed, "McRemark"))
                || valuesDiffer(firstParsed(parsed, "PurchaseReply", "采购回复"), snapValue(parsed, "PurchaseReply"));
    }

    private static boolean hasPersistedActual(Map<String, Object> fields) {
        return fields != null && !fields.isEmpty();
    }

    private static String snapValue(Map<String, String> parsed, String field) {
        String value = parsed.get("__snap:" + field);
        return value == null ? "" : value;
    }

    private List<Identity> identitiesFromExportStamp(String viewer, String version) {
        ensureMcColumns();
        String mc = viewer == null ? "" : viewer.trim();
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT CompanyCode, PurchaseOrder, ItemNo, MaterialNo FROM dbo.PVA_OpoExportStamp "
                        + "WHERE VersionNo = ? AND Mc = ?",
                version, mc);
        List<Identity> out = new ArrayList<Identity>();
        for (Map<String, Object> row : rows) {
            out.add(new Identity(
                    text(row.get("CompanyCode")),
                    text(row.get("PurchaseOrder")),
                    text(row.get("ItemNo")),
                    text(row.get("MaterialNo")),
                    "", ""));
        }
        return out;
    }

    private static final String OPO_EXPORT_STAMP_JOIN =
            "INNER JOIN dbo.PVA_OpoExportStamp s WITH (NOLOCK) ON "
                    + "s.VersionNo = o.VersionNo "
                    + "AND LTRIM(RTRIM(ISNULL(s.CompanyCode, N''))) = LTRIM(RTRIM(ISNULL(o.CompanyCode, N''))) "
                    + "AND LTRIM(RTRIM(ISNULL(s.PurchaseOrder, N''))) = LTRIM(RTRIM(ISNULL(o.PurchaseOrder, N''))) "
                    + "AND LTRIM(RTRIM(ISNULL(s.ItemNo, N''))) = LTRIM(RTRIM(ISNULL(o.ItemNo, N''))) "
                    + "AND LTRIM(RTRIM(ISNULL(s.MaterialNo, N''))) = LTRIM(RTRIM(ISNULL(o.MaterialNo, N''))) ";

    private int persistExportStampDisplayBeforeMark(String viewer, String version) {
        ensureMcColumns();
        String mc = viewer == null ? "" : viewer.trim();
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT o.* FROM dbo.PVA_Opo o WITH (NOLOCK) "
                        + OPO_EXPORT_STAMP_JOIN
                        + "WHERE o.VersionNo = ? AND s.VersionNo = ? AND s.Mc = ? "
                        + "AND NULLIF(LTRIM(RTRIM(ISNULL(o.LastSubmitUser, N''))), N'') IS NULL",
                version, version, mc);
        if (rows.isEmpty()) {
            return 0;
        }
        List<Identity> ids = new ArrayList<Identity>(rows.size());
        List<Map<String, String>> rawEditable = new ArrayList<Map<String, String>>(rows.size());
        for (Map<String, Object> row : rows) {
            ids.add(identityFromRow(row));
            rawEditable.add(snapshotOpoEditableDb(row));
        }
        reportService.enrichOpoEditRowMaps(rows, version, true);
        int persisted = 0;
        for (int i = 0; i < rows.size(); i++) {
            Map<String, Object> fields = buildOpoExportMarkAllYellowFields(rawEditable.get(i), rows.get(i));
            if (fields.isEmpty()) {
                continue;
            }
            try {
                applyOpoExportStampDisplayRowUpdate(viewer, version, ids.get(i), fields);
                persisted++;
            } catch (IllegalArgumentException ignored) {
                // 单行失败不阻断其余导出行
            }
        }
        return persisted;
    }

    private static Map<String, String> snapshotOpoEditableDb(Map<String, Object> row) {
        Map<String, String> snap = new LinkedHashMap<String, String>();
        for (String[] pair : EDITABLE) {
            snap.put(pair[0], text(row.get(pair[0])));
        }
        return snap;
    }

    private void mergeOpoMacroExportDisplayGaps(String version, List<Map<String, Object>> pendingUpdates) {
        if (pendingUpdates == null || pendingUpdates.isEmpty()) {
            return;
        }
        List<Map<String, Object>> rawRows = loadOpoRowsForPendingUpdates(version, pendingUpdates);
        if (rawRows.isEmpty()) {
            return;
        }
        Map<String, Map<String, String>> rawEditableByKey = new LinkedHashMap<String, Map<String, String>>();
        for (Map<String, Object> row : rawRows) {
            rawEditableByKey.put(identityFromRow(row).rowKey, snapshotOpoEditableDb(row));
        }
        reportService.enrichOpoEditRowMaps(rawRows, version, true);
        Map<String, Map<String, Object>> enrichedByKey = new LinkedHashMap<String, Map<String, Object>>();
        for (Map<String, Object> row : rawRows) {
            enrichedByKey.put(identityFromRow(row).rowKey, row);
        }
        for (Map<String, Object> pending : pendingUpdates) {
            Identity id = (Identity) pending.get("id");
            if (id == null) {
                continue;
            }
            Map<String, Object> enriched = enrichedByKey.get(id.rowKey);
            if (enriched == null) {
                continue;
            }
            Map<String, String> rawDb = rawEditableByKey.get(id.rowKey);
            if (rawDb == null) {
                rawDb = snapshotOpoEditableDb(enriched);
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> fields = (Map<String, Object>) pending.get("fields");
            Map<String, Object> gap = buildOpoDisplayGapFields(rawDb, enriched);
            for (Map.Entry<String, Object> entry : gap.entrySet()) {
                fields.putIfAbsent(entry.getKey(), entry.getValue());
            }
        }
    }

    private List<Map<String, Object>> loadOpoRowsForPendingUpdates(String version,
                                                                   List<Map<String, Object>> pendingUpdates) {
        Set<String> wantKeys = new LinkedHashSet<String>();
        Set<String> materials = new LinkedHashSet<String>();
        for (Map<String, Object> pending : pendingUpdates) {
            Identity id = (Identity) pending.get("id");
            if (id == null || id.materialNo.isEmpty()) {
                continue;
            }
            wantKeys.add(id.rowKey);
            materials.add(id.materialNo);
        }
        if (wantKeys.isEmpty()) {
            return new ArrayList<Map<String, Object>>();
        }
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (String materialNo : materials) {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                    "SELECT * FROM dbo.PVA_Opo WITH (NOLOCK) "
                            + "WHERE LTRIM(RTRIM(CONVERT(varchar(20), VersionNo))) = ? "
                            + "AND LTRIM(RTRIM(ISNULL(MaterialNo, N''))) = ?",
                    version, materialNo);
            for (Map<String, Object> row : rows) {
                Identity id = identityFromRow(row);
                if (wantKeys.contains(id.rowKey)) {
                    out.add(new LinkedHashMap<String, Object>(row));
                }
            }
        }
        return out;
    }

    private static Map<String, Object> buildOpoDisplayGapFields(Map<String, String> rawDb, Map<String, Object> enriched) {
        Map<String, Object> fields = new LinkedHashMap<String, Object>();
        for (String[] pair : EDITABLE) {
            String col = pair[0];
            String rawVal = rawDb == null ? "" : rawDb.get(col);
            if (!PvaInventoryEditService.isBlankStoredValue(rawVal)) {
                continue;
            }
            String displayVal = text(enriched.get(col));
            if ("CancelFlag".equals(col)) {
                displayVal = normalizeCancelFlag(displayVal);
            }
            if (displayVal.isEmpty()) {
                continue;
            }
            fields.put(col, displayVal);
        }
        return fields;
    }

    private static Map<String, Object> buildOpoExportMarkAllYellowFields(Map<String, String> rawDb,
                                                                       Map<String, Object> enriched) {
        Map<String, Object> fields = new LinkedHashMap<String, Object>();
        for (String[] pair : EDITABLE) {
            String col = pair[0];
            String rawVal = rawDb == null ? "" : rawDb.get(col);
            if (rawVal == null) {
                rawVal = "";
            }
            String displayVal = text(enriched.get(col));
            if ("CancelFlag".equals(col)) {
                displayVal = normalizeCancelFlag(displayVal);
                rawVal = normalizeCancelFlag(rawVal);
            }
            if (!valuesDiffer(displayVal, rawVal)) {
                continue;
            }
            fields.put(col, displayVal);
        }
        return fields;
    }

    private void applyOpoExportStampDisplayRowUpdate(String viewer, String version, Identity id,
                                                     Map<String, Object> fields) {
        Map<String, String> editable = normalizeEditable(fields);
        assertCancelFlagValues(editable);
        if (editable.isEmpty()) {
            return;
        }
        String projectName = editable.get("ProjectName");
        String projectNo = null;
        if (editable.containsKey("ProjectName")) {
            String[] resolved = resolveProject("", projectName == null ? "" : projectName);
            projectName = resolved[0];
            projectNo = resolved[1];
            editable.put("ProjectName", projectName);
        }
        List<String> sets = new ArrayList<String>();
        List<Object> args = new ArrayList<Object>();
        if (editable.containsKey("ProjectName")) {
            sets.add("ProjectName = ?");
            args.add(projectName);
            sets.add("ProjectNo = ?");
            args.add(projectNo == null ? "" : projectNo);
        }
        if (editable.containsKey("CancelFlag")) {
            sets.add("CancelFlag = ?");
            args.add(editable.get("CancelFlag"));
        }
        if (editable.containsKey("McRemark")) {
            sets.add("McRemark = ?");
            args.add(editable.get("McRemark"));
        }
        if (editable.containsKey("PurchaseReply")) {
            sets.add("PurchaseReply = ?");
            args.add(editable.get("PurchaseReply"));
        }
        if (sets.isEmpty()) {
            return;
        }
        args.add(version);
        args.add(id.companyCode);
        args.add(id.purchaseOrder);
        args.add(id.itemNo);
        args.add(id.materialNo);
        int n = jdbcTemplate.update(
                "UPDATE dbo.PVA_Opo SET " + String.join(", ", sets)
                        + " WHERE LTRIM(RTRIM(CONVERT(varchar(20), VersionNo))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(CompanyCode, N''))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(PurchaseOrder, N''))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(ItemNo, N''))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(MaterialNo, N''))) = ?"
                        + " AND NULLIF(LTRIM(RTRIM(ISNULL(LastSubmitUser, N''))), N'') IS NULL",
                args.toArray());
        if (n <= 0) {
            throw new IllegalArgumentException("无法更新 OPO 行");
        }
    }

    private Map<String, Object> collectChangedFields(Map<String, String> parsed) {
        Map<String, Object> fields = new LinkedHashMap<String, Object>();
        putIfPresent(fields, "ProjectName", parsed, "ProjectName", "项目");
        putIfPresent(fields, "CancelFlag", parsed, "CancelFlag", "是否取消", "是否取消 (MC选序列)", "BM", "OPOBM");
        if (fields.containsKey("CancelFlag")) {
            fields.put("CancelFlag", normalizeCancelFlag(String.valueOf(fields.get("CancelFlag"))));
        }
        putIfPresent(fields, "McRemark", parsed, "McRemark", "备注");
        putIfPresent(fields, "PurchaseReply", parsed, "采购回复", "PurchaseReply");
        return fields;
    }

    /** Excel 宏：JSON 里出现的黄列即相对导出快照有改动。 */
    private Map<String, Object> collectMacroImportFields(Map<String, String> parsed) {
        Map<String, Object> fields = collectChangedFields(parsed);
        fields.entrySet().removeIf(e -> !macroPayloadContains(parsed, String.valueOf(e.getKey())));
        return fields;
    }

    private static boolean macroPayloadContains(Map<String, String> parsed, String fieldKey) {
        if (parsed == null) {
            return false;
        }
        if ("ProjectName".equals(fieldKey)) {
            return parsed.containsKey("ProjectName") || parsed.containsKey("项目");
        }
        if ("CancelFlag".equals(fieldKey)) {
            return parsed.containsKey("CancelFlag") || parsed.containsKey("是否取消")
                    || parsed.containsKey("是否取消 (MC选序列)") || parsed.containsKey("BM") || parsed.containsKey("OPOBM");
        }
        if ("McRemark".equals(fieldKey)) {
            return parsed.containsKey("McRemark") || parsed.containsKey("备注");
        }
        if ("PurchaseReply".equals(fieldKey)) {
            return parsed.containsKey("PurchaseReply") || parsed.containsKey("采购回复");
        }
        return parsed.containsKey(fieldKey);
    }

    private static void putIfPresent(Map<String, Object> fields, String key, Map<String, String> parsed,
                                     String... aliases) {
        for (String alias : aliases) {
            if (parsed.containsKey(alias)) {
                fields.put(key, parsed.get(alias));
                return;
            }
        }
    }

    private Identity matchImportIdentity(Map<String, Identity> allowed, Map<String, String> parsed) {
        String cc = firstParsed(parsed, "CompanyCode", "公司代码");
        String po = firstParsed(parsed, "PurchaseOrder", "采购订单");
        String item = firstParsed(parsed, "ItemNo", "行项目号");
        String mat = firstParsed(parsed, "MaterialNo", "物料号");
        String key = buildRowKey(cc, po, item, mat);
        return allowed.get(key);
    }

    private Identity identityFromRow(Map<String, Object> row) {
        return new Identity(
                text(first(row, "CompanyCode", "公司代码")),
                text(first(row, "PurchaseOrder", "采购订单")),
                text(first(row, "ItemNo", "行项目号")),
                text(first(row, "MaterialNo", "物料号")),
                text(first(row, "ProjectName", "项目")),
                text(first(row, "ProjectNo", "项目号")));
    }

    private void assertRowAllowed(String viewer, String version, Identity id) {
        String restrictMc = viewAllService.inventoryEditRestrictMc(viewer);
        if (restrictMc == null) {
            if (!viewAllService.isInventoryReviewer(viewer)) {
                throw new IllegalArgumentException("当前账号仅可查看，不能上传或修改");
            }
            return;
        }
        if (restrictMc.isEmpty()) {
            throw new IllegalArgumentException("未登录，不能上传或修改");
        }
        List<Map<String, Object>> probe = reportService.queryOpoEditRows(viewer, version, false);
        Identity match = null;
        for (Map<String, Object> row : probe) {
            Identity rid = identityFromRow(row);
            if (rid.rowKey.equals(id.rowKey)) {
                match = rid;
                break;
            }
        }
        if (match == null) {
            throw new IllegalArgumentException("无权修改该行");
        }
        if (!isEmptyProject(match.projectNo, match.projectName)
                && !viewerHoldsCurrentProjectMcOrPc(viewer, match)) {
            throw new IllegalArgumentException("仅该项目当前所属 MC 或 PC 可修改，请重新导出后再提交");
        }
    }

    private static boolean isEmptyProject(String projectNo, String projectName) {
        return text(projectNo).isEmpty() && text(projectName).isEmpty();
    }

    private boolean viewerHoldsCurrentProjectMcOrPc(String viewer, Identity id) {
        String restrictMc = viewAllService.inventoryEditRestrictMc(viewer);
        if (restrictMc == null) {
            return true;
        }
        if (restrictMc.isEmpty() || id == null) {
            return false;
        }
        Map<String, String> info = loadProjectInfo(id.projectNo, id.projectName);
        return PvaMcScope.viewerHoldsProjectMcOrPc(restrictMc, id.projectNo, id.projectName,
                info.get("mc"), info.get("pc"));
    }

    private Map<String, String> loadProjectInfo(String projectNo, String projectName) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT TOP 1 ProjectNo, ProjectName, Mc, Pc FROM dbo.PVA_ProjectList "
                        + "WHERE (? <> N'' AND LTRIM(RTRIM(ProjectNo)) = ?) "
                        + "   OR (? <> N'' AND LTRIM(RTRIM(ProjectName)) = ?) "
                        + "   OR (? <> N'' AND LTRIM(RTRIM(ProjectNameMerged)) = ?) "
                        + "ORDER BY CASE WHEN ? <> N'' AND LTRIM(RTRIM(ProjectNo)) = ? THEN 0 ELSE 1 END",
                text(projectNo), text(projectNo),
                text(projectName), text(projectName),
                text(projectName), text(projectName),
                text(projectNo), text(projectNo));
        Map<String, String> out = new LinkedHashMap<String, String>();
        if (rows.isEmpty()) {
            out.put("mc", "");
            out.put("pc", "");
            out.put("projectNo", text(projectNo));
            out.put("projectName", text(projectName));
            return out;
        }
        Map<String, Object> row = rows.get(0);
        out.put("mc", text(row.get("Mc")));
        out.put("pc", text(row.get("Pc")));
        out.put("projectNo", text(row.get("ProjectNo")));
        out.put("projectName", text(row.get("ProjectName")));
        return out;
    }

    private static boolean valuesDiffer(String a, String b) {
        return !text(a).equals(text(b));
    }

    private static void assertCancelFlagValues(Map<String, String> editable) {
        if (editable == null || !editable.containsKey("CancelFlag")) {
            return;
        }
        String v = normalizeCancelFlag(editable.get("CancelFlag"));
        if (v.isEmpty()) {
            editable.put("CancelFlag", "无法取消");
            return;
        }
        if (!"无法取消".equals(v) && !"否".equals(v) && !"Hold".equalsIgnoreCase(v) && !"取消尾单".equals(v)
                && !"是".equals(v)) {
            throw new IllegalArgumentException("是否取消只能填「无法取消」「否」「Hold」或「取消尾单」");
        }
        editable.put("CancelFlag", v);
    }

    /** OPO BM / 是否取消 (MC选序列)：仅 是、否。 */
    public static String normalizeCancelFlag(String raw) {
        if (raw == null) {
            return "无法取消";
        }
        String v = raw.trim();
        if (v.isEmpty()) {
            return "无法取消";
        }
        if ("Hold".equalsIgnoreCase(v)) {
            return "Hold";
        }
        if ("取消尾单".equals(v)) {
            return "取消尾单";
        }
        if ("无法取消".equals(v)) {
            return "无法取消";
        }
        if ("是".equals(v) || "Y".equalsIgnoreCase(v) || "yes".equalsIgnoreCase(v) || "1".equals(v)) {
            return "取消尾单";
        }
        if ("否".equals(v) || "N".equalsIgnoreCase(v) || "no".equalsIgnoreCase(v) || "0".equals(v)) {
            return "否";
        }
        return v;
    }

    private Map<String, Object> loadOpoRowForKind(String version, Identity id) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT TOP 1 MaterialNo, MaterialGroup, ProjectName FROM dbo.PVA_Opo WITH (NOLOCK) "
                        + "WHERE LTRIM(RTRIM(CONVERT(varchar(20), VersionNo))) = ? "
                        + "AND LTRIM(RTRIM(ISNULL(CompanyCode, N''))) = ? "
                        + "AND LTRIM(RTRIM(ISNULL(PurchaseOrder, N''))) = ? "
                        + "AND LTRIM(RTRIM(ISNULL(ItemNo, N''))) = ? "
                        + "AND LTRIM(RTRIM(ISNULL(MaterialNo, N''))) = ?",
                version, id.companyCode, id.purchaseOrder, id.itemNo, id.materialNo);
        return rows.isEmpty() ? new LinkedHashMap<String, Object>() : rows.get(0);
    }

    private int stampSubmitRows(String viewer, String version, List<Identity> rows) {
        if (rows == null || rows.isEmpty()) {
            return 0;
        }
        String user = viewer == null ? "" : viewer.trim();
        int stamped = 0;
        for (Identity id : rows) {
            stamped += jdbcTemplate.update(
                    "UPDATE dbo.PVA_Opo SET LastSubmitUser = ?, LastSubmitTime = GETDATE(), UpdatedFlag = N'Y' "
                            + "WHERE LTRIM(RTRIM(CONVERT(varchar(20), VersionNo))) = ?"
                            + " AND LTRIM(RTRIM(ISNULL(CompanyCode, N''))) = ?"
                            + " AND LTRIM(RTRIM(ISNULL(PurchaseOrder, N''))) = ?"
                            + " AND LTRIM(RTRIM(ISNULL(ItemNo, N''))) = ?"
                            + " AND LTRIM(RTRIM(ISNULL(MaterialNo, N''))) = ?",
                    user.isEmpty() ? null : user, version,
                    id.companyCode, id.purchaseOrder, id.itemNo, id.materialNo);
        }
        return stamped;
    }

    private Map<String, String> normalizeEditable(Map<String, Object> fields) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        if (fields == null) {
            return out;
        }
        for (String[] pair : EDITABLE) {
            Object v = fields.get(pair[0]);
            if (v == null) {
                v = fields.get(pair[1]);
            }
            if (v != null) {
                if ("CancelFlag".equals(pair[0])) {
                    out.put(pair[0], normalizeCancelFlag(text(v)));
                } else {
                    out.put(pair[0], text(v));
                }
            }
        }
        return out;
    }

    private Map<String, Object> mapDisplayRow(Map<String, Object> row) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("CompanyCode", first(row, "公司代码", "CompanyCode"));
        out.put("PurchaseOrder", first(row, "采购订单", "PurchaseOrder"));
        out.put("ItemNo", first(row, "行项目号", "ItemNo"));
        out.put("MaterialNo", first(row, "物料号", "MaterialNo"));
        out.put("MaterialDesc", first(row, "物料描述", "MaterialDesc"));
        out.put("MaterialCategory", first(row, "物料分类", "MaterialCategory"));
        if (text(first(row, "物料分类", "MaterialCategory")).isEmpty()) {
            out.put("MaterialCategory", PvaStockKind.opoNotifyCategory(
                    text(first(row, "项目", "ProjectName")), row));
        }
        out.put("OpenQty", first(row, "未清数量", "OpenQty"));
        out.put("LocalCurrencyTotalAmt", first(row, "本位币总额", "LocalCurrencyTotalAmt"));
        out.put("ProjectNo", first(row, "项目号", "ProjectNo"));
        out.put("ProjectName", first(row, "项目", "ProjectName"));
        String cancelFlag = text(first(row, "是否取消", "CancelFlag"));
        if (cancelFlag.isEmpty() || "NA".equalsIgnoreCase(cancelFlag)) {
            cancelFlag = "无法取消";
        } else {
            cancelFlag = normalizeCancelFlag(cancelFlag);
        }
        out.put("CancelFlag", cancelFlag);
        out.put("McRemark", first(row, "备注", "McRemark", "Remark"));
        out.put("PurchaseReply", first(row, "采购回复", "PurchaseReply"));
        out.put("Pm", first(row, "PM", "Pm"));
        out.put("Mc", first(row, "MC", "Mc"));
        out.put("Pc", first(row, "PC", "Pc"));
        out.put("LastSubmitUser", first(row, "提交人", "LastSubmitUser"));
        out.put("LastSubmitTime", PvaDateTimes.formatDateTime(first(row, "提交时间", "LastSubmitTime")));
        out.put("UpdatedFlag", first(row, "是否已完成更新", "UpdatedFlag"));
        out.put("foreignSubmit", Boolean.valueOf(PvaInventoryEditService.isForeignSubmitRow(out)));
        return out;
    }

    private Map<String, String[]> loadProjectListLookupCached() {
        long now = System.currentTimeMillis();
        Map<String, String[]> cached = cachedProjectListLookup;
        if (cached != null && now - cachedProjectListLookupAt < PROJECT_LOOKUP_CACHE_MS) {
            return cached;
        }
        Map<String, String[]> fresh = PvaProjectListLookupUtil.buildLookup(jdbcTemplate);
        cachedProjectListLookup = fresh;
        cachedProjectListLookupAt = now;
        return fresh;
    }

    private void assertSubmitProjectName(Map<String, String> editable) {
        if (editable == null || !editable.containsKey("ProjectName")) {
            return;
        }
        String err = PvaProjectListLookupUtil.validateKnownProjectName(
                editable.get("ProjectName"), loadProjectListLookupCached());
        if (err != null) {
            throw new IllegalArgumentException(err);
        }
    }

    private String[] resolveProject(String projectNo, String projectName) {
        String name = text(projectName);
        String no = text(projectNo);
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT TOP 1 ProjectNo, ProjectName FROM dbo.PVA_ProjectList "
                        + "WHERE (? <> N'' AND LTRIM(RTRIM(ProjectName)) = ?) "
                        + "   OR (? <> N'' AND LTRIM(RTRIM(ProjectNo)) = ?) "
                        + "   OR (? <> N'' AND LTRIM(RTRIM(ProjectNameMerged)) = ?)",
                name, name, no, no, name, name);
        if (!rows.isEmpty()) {
            return new String[]{
                    text(rows.get(0).get("ProjectName")),
                    text(rows.get(0).get("ProjectNo"))
            };
        }
        return new String[]{name, no};
    }

    private Map<String, Object> baseMeta(String viewer, String version, String restrictMc, boolean canEdit) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("versionNo", version);
        out.put("mc", viewer == null ? "" : viewer.trim());
        out.put("viewAll", Boolean.valueOf(restrictMc == null));
        out.put("canEdit", Boolean.valueOf(canEdit));
        out.put("versionEditable", Boolean.valueOf(isEditableVersion(version)));
        out.put("currentMonthVersion", importService.currentMonthVersion());
        return out;
    }

    private List<Map<String, Object>> buildColumns(boolean canEdit) {
        List<Map<String, Object>> columns = new ArrayList<Map<String, Object>>();
        for (String[] item : DISPLAY) {
            Map<String, Object> col = new LinkedHashMap<String, Object>();
            col.put("field", item[0]);
            col.put("label", item[1]);
            col.put("editable", Boolean.valueOf(canEdit && "true".equals(item[2])));
            columns.add(col);
        }
        return columns;
    }

    private void assertCanEdit(String viewer) {
        if (!viewAllService.canEditInventoryData(viewer)) {
            throw new IllegalArgumentException("当前账号仅可查看，不能上传或修改");
        }
    }

    private void assertEditableVersion(String version) {
        if (!isEditableVersion(version)) {
            throw new IllegalArgumentException("仅提交版本（" + importService.currentMonthVersion() + "）OPO 可修改，更早版本只读");
        }
    }

    private static void appendSubmitAudit(List<String> sets, List<Object> args, String viewer) {
        String user = viewer == null ? "" : viewer.trim();
        sets.add("LastSubmitUser = ?");
        args.add(user.isEmpty() ? null : user);
        sets.add("LastSubmitTime = GETDATE()");
        sets.add("UpdatedFlag = ?");
        args.add("Y");
    }

    static String buildRowKey(String companyCode, String purchaseOrder, String itemNo, String materialNo) {
        return joinKey(companyCode, purchaseOrder, itemNo, materialNo);
    }

    private static Identity parseRowKey(String rowKey) {
        String[] parts = (rowKey == null ? "" : rowKey).split(String.valueOf(KEY_SEP), -1);
        if (parts.length < 4) {
            throw new IllegalArgumentException("无效 rowKey");
        }
        return new Identity(parts[0], parts[1], parts[2], parts[3], "", "");
    }

    private static String joinKey(String... parts) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < parts.length; i++) {
            if (i > 0) {
                sb.append(KEY_SEP);
            }
            sb.append(parts[i] == null ? "" : parts[i]);
        }
        return sb.toString();
    }

    private static int countForeignSubmit(List<Map<String, Object>> rows) {
        int n = 0;
        for (Map<String, Object> row : rows) {
            if (Boolean.TRUE.equals(row.get("foreignSubmit"))) {
                n++;
            }
        }
        return n;
    }

    private String normalizeVersion(String versionNo) {
        String version = versionNo == null ? "" : versionNo.trim();
        if (version.isEmpty()) {
            version = importService.currentMonthVersion();
        }
        return version;
    }

    private static String text(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }

    private static Object first(Map<String, Object> row, String... keys) {
        for (String key : keys) {
            if (row != null && row.containsKey(key) && row.get(key) != null) {
                return row.get(key);
            }
        }
        return "";
    }

    private static String firstParsed(Map<String, String> row, String... keys) {
        for (String key : keys) {
            if (row.containsKey(key) && row.get(key) != null && !row.get(key).isEmpty()) {
                return row.get(key);
            }
        }
        return "";
    }

    static final class Identity {
        final String companyCode;
        final String purchaseOrder;
        final String itemNo;
        final String materialNo;
        final String projectName;
        final String projectNo;
        final String rowKey;

        Identity(String companyCode, String purchaseOrder, String itemNo, String materialNo,
                 String projectName, String projectNo) {
            this.companyCode = companyCode == null ? "" : companyCode;
            this.purchaseOrder = purchaseOrder == null ? "" : purchaseOrder;
            this.itemNo = itemNo == null ? "" : itemNo;
            this.materialNo = materialNo == null ? "" : materialNo;
            this.projectName = projectName == null ? "" : projectName;
            this.projectNo = projectNo == null ? "" : projectNo;
            this.rowKey = buildRowKey(this.companyCode, this.purchaseOrder, this.itemNo, this.materialNo);
        }
    }
}
