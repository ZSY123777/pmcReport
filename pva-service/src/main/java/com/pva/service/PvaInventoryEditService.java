package com.pva.service;

import com.pva.PvaMcScope;
import com.pva.excel.PvaInventoryEditableOptions;
import com.pva.excel.PvaInventoryImportExcelParser;
import com.pva.excel.PvaStockKind;
import com.pva.feishu.PvaFeishuNotifyClient;
import com.pva.feishu.PvaInventoryMcNotifyDebouncer;
import com.pva.feishu.PvaInventoryProjectNotifyService;
import com.pva.util.PvaDateTimes;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class PvaInventoryEditService {

    private static final char KEY_SEP = '\u001E';
    private static final int WEB_IMPORT_IN_BATCH = 400;
    private static final long PROJECT_LOOKUP_CACHE_MS = 60_000L;
    private static final ConcurrentHashMap<String, Object> VERSION_RULE_PERSIST_LOCKS = new ConcurrentHashMap<String, Object>();

    private static final String[][] EDITABLE = {
            {"ProjectName", "项目"},
            {"MaterialBelong", "物料归属"},
            {"Advice", "处理建议"},
            {"SharedType", "公用/专用"},
            {"Remark", "备注"},
            {"ConsumeRule", "消耗规则"},
            {"ConsumeRemark", "消耗原因备注"}
    };

    public static Set<String> editableExportHeaders() {
        Set<String> headers = new LinkedHashSet<String>();
        for (String[] pair : EDITABLE) {
            headers.add(pair[1]);
        }
        return headers;
    }

    /** MC 维护导出：去掉内部匹配用辅助列，其余业务列保留。 */
    public static Set<String> inventoryEditExportExcludedHeaders() {
        return new LinkedHashSet<String>(Arrays.asList(
                "辅助列", "匹配项目号", "项目来源", "消耗规则来源"
        ));
    }

    private static final String[][] DISPLAY = {
            {"Plant", "工厂", "false"},
            {"MaterialNo", "物料号", "false"},
            {"MaterialDesc", "物料描述", "false"},
            {"MaterialCategory", "物料分类", "false"},
            {"StorageLocation", "仓库", "false"},
            {"StockQty", "数量", "false"},
            {"GroupTotalAmt", "价值", "false"},
            {"ProjectNo", "项目号", "false"},
            {"ProjectName", "项目", "true"},
            {"MaterialBelong", "物料归属", "true"},
            {"Advice", "处理建议", "true"},
            {"SharedType", "公用/专用", "true"},
            {"Remark", "备注", "true"},
            {"ConsumeRule", "消耗规则", "true"},
            {"ConsumeRemark", "消耗原因备注", "true"},
            {"StrategyFlag", "是否策略", "false"},
            {"Pm", "PM", "false"},
            {"Mc", "MC", "false"},
            {"Pc", "PC", "false"},
            {"LastSubmitUser", "提交人", "false"},
            {"LastSubmitTime", "提交时间", "false"},
            {"UpdatedFlag", "是否已完成更新", "false"}
    };

    private static final Set<String> IGNORED_IMPORT_HEADERS = new LinkedHashSet<String>(Arrays.asList(
            "是否策略", "PM", "MC", "PC", "项目号", "StrategyFlag",
            "Pm", "Mc", "Pc", "ProjectNo", "UploadTime", "VersionNo", "AuxKey", "ProjectManual",
            "ConsumeManual", "PrevConsumeRule", "项目来源", "消耗规则来源", "辅助列", "周别", "项目组", "匹配项目号",
            "提交人", "LastSubmitUser", "提交时间", "LastSubmitTime", "是否已完成更新", "UpdatedFlag", "已更新"
    ));

    private final JdbcTemplate jdbcTemplate;
    private final PvaViewAllService viewAllService;
    private final PvaReportService reportService;
    private final PvaImportService importService;
    private final PvaInventoryXlsmExporter xlsmExporter;
    private final PvaInventoryRuleService inventoryRuleService;
    private final PvaInventoryProjectNotifyService projectNotifyService;
    private final PvaInventoryMcNotifyDebouncer mcNotifyDebouncer;
    private final PvaProjectListService projectListService;

    private volatile Map<String, String[]> cachedProjectListLookup;
    private volatile long cachedProjectListLookupAt;

    public PvaInventoryEditService(@Qualifier("jdbcTemplate") JdbcTemplate jdbcTemplate,
                                   PvaViewAllService viewAllService,
                                   PvaReportService reportService,
                                   PvaImportService importService,
                                   PvaInventoryXlsmExporter xlsmExporter,
                                   PvaInventoryRuleService inventoryRuleService,
                                   PvaInventoryProjectNotifyService projectNotifyService,
                                   PvaInventoryMcNotifyDebouncer mcNotifyDebouncer,
                                   PvaProjectListService projectListService) {
        this.jdbcTemplate = jdbcTemplate;
        this.viewAllService = viewAllService;
        this.reportService = reportService;
        this.importService = importService;
        this.xlsmExporter = xlsmExporter;
        this.inventoryRuleService = inventoryRuleService;
        this.projectNotifyService = projectNotifyService;
        this.mcNotifyDebouncer = mcNotifyDebouncer;
        this.projectListService = projectListService;
    }

    public boolean isEditableVersion(String versionNo) {
        return normalizeVersion(versionNo).equals(importService.currentMonthVersion());
    }

    public Map<String, Object> list(String viewer, String versionNo) {
        String version = normalizeVersion(versionNo);
        String restrictMc = viewAllService.inventoryEditRestrictMc(viewer);
        boolean roleCanEdit = viewAllService.canEditInventoryData(viewer);
        boolean versionEditable = isEditableVersion(version);
        boolean canEdit = roleCanEdit && versionEditable;
        if (restrictMc != null && restrictMc.isEmpty()) {
            Map<String, Object> empty = baseMeta(viewer, version, restrictMc, canEdit, versionEditable);
            empty.put("columns", buildColumns(canEdit));
            empty.put("rows", new ArrayList<Map<String, Object>>());
            return empty;
        }
        List<Map<String, Object>> rows = reportService.queryInventoryEditRows(viewer, version, false);
        Map<String, Identity> identities = loadIdentities(version);
        List<Map<String, Object>> displayRows = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = mapDisplayRow(row);
            String rowKey = inventoryListRowKey(row, identities);
            item.put("_rowKey", rowKey);
            item.put("rowKey", rowKey);
            displayRows.add(item);
        }
        sortForeignSubmitFirst(displayRows);
        Map<String, Object> out = baseMeta(viewer, version, restrictMc, canEdit, versionEditable);
        out.put("columns", buildColumns(canEdit));
        out.put("rows", displayRows);
        out.put("foreignSubmitCount", Integer.valueOf(countForeignSubmit(displayRows)));
        return out;
    }

    public Map<String, Object> update(String viewer, String versionNo, String rowKey, Map<String, Object> fields) {
        return update(viewer, versionNo, rowKey, fields, true, null);
    }

    private Map<String, Object> update(String viewer, String versionNo, String rowKey, Map<String, Object> fields,
                                       boolean clearCache, List<PendingMcTransfer> mcTransfersOut) {
        String version = normalizeVersion(versionNo);
        assertCanEdit(viewer);
        assertEditableVersion(version);
        String restrictMc = viewAllService.inventoryEditRestrictMc(viewer);
        Identity id = parseRowKey(rowKey);
        id = reloadIdentityFromDb(version, id);
        if (id == null) {
            throw new IllegalArgumentException("找不到可更新的库存行");
        }
        assertRowAllowed(viewer, version, id, restrictMc);

        Map<String, String> editable = normalizeEditable(fields);
        if (editable.isEmpty()) {
            throw new IllegalArgumentException("没有可更新的字段");
        }
        assertEditableEnumValues(editable);
        // 防呆：继续使用 + 无法消耗 冲突。改单个字段时要用库内另一字段补齐再判断
        if (editable.containsKey("Advice") || editable.containsKey("ConsumeRule")) {
            assertAdviceRuleNotConflict(editable, loadDisplayValuesForIdentity(version, id));
        }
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
            if (valuesDiffer(projectName, dbName) || valuesDiffer(projectNo == null ? "" : projectNo, dbNo)) {
                projectChanged = true;
                Map<String, String> oldProject = loadProjectInfo(id.projectNo, id.projectName);
                oldMc = text(oldProject.get("mc"));
                oldPc = text(oldProject.get("pc"));
                editable.put("ProjectName", projectName);
                editable.put("ProjectNo", text(projectNo));
            } else {
                editable.remove("ProjectName");
            }
        }

        boolean consumeChanged = false;
        for (String col : Arrays.asList("MaterialBelong", "Advice", "SharedType", "Remark", "ConsumeRule", "ConsumeRemark")) {
            if (editable.containsKey(col)) {
                consumeChanged = true;
                break;
            }
        }

        List<String> sets = new ArrayList<String>();
        List<Object> args = new ArrayList<Object>();
        for (Map.Entry<String, String> entry : editable.entrySet()) {
            sets.add(entry.getKey() + " = ?");
            args.add(blankToNull(entry.getValue()));
        }
        if (projectChanged) {
            sets.add("ProjectManual = ?");
            args.add(Integer.valueOf(1));
            if (!isEmptyProject(id.projectNo, id.projectName) && !viewerHoldsCurrentProjectMc(viewer, id)) {
                throw new IllegalArgumentException("仅该项目当前所属 MC 或 PC 可修改项目，请重新导出后再提交");
            }
        }
        if (consumeChanged) {
            sets.add("ConsumeManual = ?");
            args.add(Integer.valueOf(1));
        }
        appendSubmitAudit(sets, args, viewer);

        StringBuilder sql = new StringBuilder("UPDATE dbo.PVA_RdInventory SET ");
        for (int i = 0; i < sets.size(); i++) {
            if (i > 0) {
                sql.append(", ");
            }
            sql.append(sets.get(i));
        }
        sql.append(" WHERE VersionNo = ?");
        args.add(version);
        appendIdentityWhere(sql, args, id);

        int updated = jdbcTemplate.update(sql.toString(), args.toArray());
        if (updated <= 0) {
            throw new IllegalArgumentException("找不到可更新的库存行");
        }

        if (clearCache) {
            reportService.clearFactsCache();
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("rowKey", rowKey);
        out.put("updated", Integer.valueOf(updated));
        String submitUser = viewer == null ? "" : viewer.trim();
        out.put("lastSubmitUser", submitUser);
        out.put("lastSubmitTime", PvaDateTimes.nowDateTime());
        out.put("updatedFlag", "Y");
        for (String[] pair : EDITABLE) {
            if (editable.containsKey(pair[0])) {
                out.put(pair[0], editable.get(pair[0]));
            }
        }
        if (projectChanged) {
            Map<String, String> info = loadProjectInfo(projectNo, projectName);
            out.put("projectNo", info.get("projectNo"));
            out.put("projectName", info.get("projectName"));
            out.put("pm", info.get("pm"));
            out.put("mc", info.get("mc"));
            out.put("pc", info.get("pc"));
            out.put("strategyFlag", strategyFlag(id.storageLocation));
            String newMc = text(info.get("mc"));
            PendingMcTransfer transfer = new PendingMcTransfer();
            transfer.submitUser = submitUser;
            transfer.materialNo = id.materialNo;
            transfer.projectNo = info.get("projectNo");
            transfer.projectName = info.get("projectName");
            transfer.oldPc = oldPc;
            transfer.pc = info.get("pc");
            transfer.oldMc = oldMc;
            transfer.newMc = newMc;
            transfer.stockKind = loadInventoryStockKind(version, id);
            if (mcTransfersOut != null) {
                mcTransfersOut.add(transfer);
            } else {
                flushMcTransferNotifies(viewer, version,
                        java.util.Collections.singletonList(transfer), false);
            }
        }
        return out;
    }

    public Map<String, Object> importExcel(String viewer, String versionNo, MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请选择 Excel 文件");
        }
        assertCanEdit(viewer);
        String version = normalizeVersion(versionNo);
        assertEditableVersion(version);
        PvaInventoryImportExcelParser.ParsedWorkbook parsed =
                PvaInventoryImportExcelParser.parseWorkbook(file.getInputStream());
        Map<String, Object> out = importParsedRows(viewer, version, parsed.inventoryRows, false, false, true);
        mcNotifyDebouncer.flushPending(viewer, version);
        return out;
    }

    public Map<String, Object> importProjectListJsonRows(String viewer, List<Map<String, Object>> rows) {
        throw new IllegalArgumentException("项目清单仅供参考，XLSM 暂不提交项目清单");
    }

    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importJsonRows(String viewer, String versionNo, List<Map<String, Object>> rows) {
        return importJsonRows(viewer, versionNo, rows, true, false);
    }

    /** Excel 宏 batched import-json：推迟规则/缓存到批次末，加快多批提交。 */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> importExportJsonRows(String viewer, String versionNo, List<Map<String, Object>> rows) {
        return importJsonRows(viewer, versionNo, rows, true, true);
    }

    private Map<String, Object> importJsonRows(String viewer, String versionNo, List<Map<String, Object>> rows,
                                                 boolean requireExportStamp, boolean deferSideEffects) {
        if (rows == null || rows.isEmpty()) {
            throw new IllegalArgumentException("没有可导入的数据");
        }
        List<Map<String, String>> parsedRows = new ArrayList<Map<String, String>>();
        for (Map<String, Object> row : rows) {
            Map<String, String> parsed = new LinkedHashMap<String, String>();
            if (row != null) {
                for (Map.Entry<String, Object> entry : row.entrySet()) {
                    parsed.put(entry.getKey(), text(entry.getValue()));
                }
            }
            parsedRows.add(parsed);
        }
        String version = normalizeVersion(versionNo);
        assertCanEdit(viewer);
        assertEditableVersion(version);
        return importParsedRows(viewer, version, parsedRows, requireExportStamp, deferSideEffects);
    }

    private static final java.util.Set<String> ALLOWED_CONSUME_RULES = new java.util.LinkedHashSet<String>(
            java.util.Arrays.asList("正常消耗", "缓慢消耗", "无法消耗"));

    private Map<String, Object> importParsedRows(String viewer, String version, List<Map<String, String>> parsedRows,
                                                 boolean requireExportStamp) {
        return importParsedRows(viewer, version, parsedRows, requireExportStamp, false, false);
    }

    private Map<String, Object> importParsedRows(String viewer, String version, List<Map<String, String>> parsedRows,
                                                 boolean requireExportStamp, boolean deferSideEffects) {
        return importParsedRows(viewer, version, parsedRows, requireExportStamp, deferSideEffects, false);
    }

    /**
     * @param excelFileImport 仅页面「导入 Excel 文件」。宏 import-json 须为 false，只提交变更字段。
     */
    private Map<String, Object> importParsedRows(String viewer, String version, List<Map<String, String>> parsedRows,
                                                 boolean requireExportStamp, boolean deferSideEffects,
                                                 boolean excelFileImport) {
        boolean webExcelImport = !requireExportStamp;
        boolean macroExportImport = requireExportStamp && !webExcelImport;
        if (webExcelImport || excelFileImport || macroExportImport) {
            preflightValidateSubmitProjectNames(parsedRows);
        }
        Map<String, String> qtyByKey = null;
        Map<String, Identity> allowed;
        Map<String, Map<String, String>> dbCache;
        if (excelFileImport) {
            List<Map<String, Object>> visible = reportService.queryInventoryEditRows(viewer, version, false);
            allowed = new LinkedHashMap<String, Identity>();
            qtyByKey = new HashMap<String, String>();
            if (visible != null) {
                for (Map<String, Object> row : visible) {
                    Identity id = inventoryIdentityFromRow(row);
                    if (!allowed.containsKey(id.rowKey)) {
                        allowed.put(id.rowKey, id);
                    }
                    qtyByKey.put(id.rowKey, text(first(row, "StockQty", "数量")));
                }
            }
            dbCache = buildWebImportDbCache(version, parsedRows);
        } else if (webExcelImport) {
            allowed = scopedIdentitiesAsMapForWebImport(viewer, version);
            dbCache = buildWebImportDbCache(version, parsedRows);
        } else {
            allowed = scopedIdentitiesAsMap(viewer, version);
            dbCache = buildWebImportDbCache(version, parsedRows);
        }

        int matched = 0;
        int updated = 0;
        int skipped = 0;
        int unchanged = 0;
        int skippedForeign = 0;
        List<String> validationErrors = new ArrayList<String>();
        List<Map<String, Object>> pendingUpdates = new ArrayList<Map<String, Object>>();
        List<Identity> excelStampRows = new ArrayList<Identity>();
        List<Identity> macroSubmitStampRows = new ArrayList<Identity>();
        Set<String> seenRowKeys = new HashSet<String>();
        Map<String, String[]> projectLookupForCompare = webExcelImport ? loadProjectListLookupCached() : null;

        for (int i = 0; i < parsedRows.size(); i++) {
            Map<String, String> parsed = filterSubmitImportRow(parsedRows.get(i));
            String materialNo = parsedMaterialNo(parsed);
            if (materialNo.isEmpty()) {
                skipped++;
                continue;
            }
            Identity id = excelFileImport
                    ? matchSourceIdentity(allowed, parsed, qtyByKey)
                    : matchImportIdentity(allowed, parsed);
            String rowLabel = "物料号 " + materialNo;
            if (id != null && !seenRowKeys.add(id.rowKey)) {
                validationErrors.add(rowLabel + "：重复行（同一工厂/物料号/仓库在同一提交中只能出现一次）");
                continue;
            }
            Map<String, String> dbValues = id == null ? null : dbCache.get(id.rowKey);
            if (!excelFileImport && webExcelImport && id != null && dbValues != null
                    && !hasEditableFieldChanges(parsed, dbValues, projectLookupForCompare)) {
                unchanged++;
                continue;
            }
            String validationError = validateImportRow(viewer, version, rowLabel, parsed, id,
                    dbValues, requireExportStamp, excelFileImport);
            if (validationError != null) {
                validationErrors.add(validationError);
                continue;
            }
            matched++;
            Map<String, Object> fields = excelFileImport
                    ? collectImportedYellowFields(parsed)
                    : macroExportImport
                    ? collectMacroImportFields(parsed, dbValues, projectLookupForCompare)
                    : collectChangedEditableFields(parsed, dbValues, projectLookupForCompare);
            if (excelFileImport && !viewAllService.isInventoryFullSubmitUser(viewer)) {
                skippedForeign += dropForeignYellow(fields, parsed, dbValues, viewer);
            }
            if (fields.isEmpty()) {
                unchanged++;
                continue;
            }
            if (excelFileImport) {
                excelStampRows.add(id);
            } else if (macroExportImport && id != null) {
                macroSubmitStampRows.add(id);
            }
            Map<String, Object> pending = new LinkedHashMap<String, Object>();
            pending.put("index", Integer.valueOf(i));
            pending.put("id", id);
            pending.put("fields", fields);
            pending.put("snapProject", hasSnap(parsed) ? snapValue(parsed, "ProjectName") : "");
            pending.put("countChange", Boolean.valueOf(!excelFileImport
                    || hasEditableFieldChanges(parsed, dbValues, projectLookupForCompare)));
            pendingUpdates.add(pending);
        }

        if (!validationErrors.isEmpty()) {
            throw new IllegalArgumentException(formatValidationErrors(validationErrors));
        }

        preflightAdviceRuleConflictsForSubmit(viewer, version, parsedRows, allowed, qtyByKey, excelFileImport);

        if (macroExportImport && !pendingUpdates.isEmpty()) {
            mergeMacroExportDisplayGaps(version, pendingUpdates, dbCache);
        }

        List<String> errors = new ArrayList<String>();
        List<String> updatedRowLabels = new ArrayList<String>();
        List<PendingMcTransfer> mcTransfers = new ArrayList<PendingMcTransfer>();
        if (webExcelImport || requireExportStamp) {
            String restrictMc = viewAllService.inventoryEditRestrictMc(viewer);
            Map<String, String[]> projectLookup = loadProjectListLookupCached();
            if (excelFileImport) {
                updated += applyExcelImportsBatched(viewer, version, pendingUpdates, restrictMc, projectLookup,
                        mcTransfers, errors, updatedRowLabels);
            } else if (macroExportImport) {
                updated += applyMacroExportImportsBatched(viewer, version, pendingUpdates, restrictMc, projectLookup,
                        mcTransfers, errors, updatedRowLabels);
            } else {
                for (Map<String, Object> pending : pendingUpdates) {
                    int index = ((Integer) pending.get("index")).intValue();
                    Identity id = (Identity) pending.get("id");
                    @SuppressWarnings("unchecked")
                    Map<String, Object> fields = (Map<String, Object>) pending.get("fields");
                    try {
                        applyWebImportRowUpdate(viewer, version, id, fields, restrictMc, projectLookup, mcTransfers,
                                false, text(pending.get("snapProject")));
                        updated++;
                        updatedRowLabels.add(formatUpdatedRowLabel(id));
                    } catch (Exception ex) {
                        errors.add("第 " + (index + 2) + " 行: " + ex.getMessage());
                    }
                }
            }
        } else {
            boolean clearCachePerRow = !deferSideEffects;
            for (Map<String, Object> pending : pendingUpdates) {
                int index = ((Integer) pending.get("index")).intValue();
                Identity id = (Identity) pending.get("id");
                @SuppressWarnings("unchecked")
                Map<String, Object> fields = (Map<String, Object>) pending.get("fields");
                try {
                    update(viewer, version, id.rowKey, fields, clearCachePerRow, mcTransfers);
                    updated++;
                    updatedRowLabels.add(formatUpdatedRowLabel(id));
                } catch (Exception ex) {
                    errors.add("第 " + (index + 2) + " 行: " + ex.getMessage());
                }
            }
        }

        if (!errors.isEmpty()) {
            throw new IllegalArgumentException(formatValidationErrors(errors));
        }

        int submitted = updated;
        if (excelFileImport) {
            submitted = stampExcelFileRows(viewer, version, excelStampRows);
        } else if (requireExportStamp && !macroSubmitStampRows.isEmpty()) {
            submitted = stampExcelFileRows(viewer, version, macroSubmitStampRows);
        }

        scheduleMcTransferNotifiesAfterCommit(viewer, version, mcTransfers, !webExcelImport);

        Set<String> touchedMaterials = new LinkedHashSet<String>();
        boolean needRulePersist = false;
        for (Map<String, Object> pending : pendingUpdates) {
            Identity id = (Identity) pending.get("id");
            if (id != null && !id.materialNo.isEmpty()) {
                touchedMaterials.add(id.materialNo);
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> fields = (Map<String, Object>) pending.get("fields");
            if (needsRulePersist(fields)) {
                needRulePersist = true;
            }
        }
        if (macroExportImport && !excelFileImport && updated > 0) {
            if (needRulePersist) {
                persistComputedInventoryRules(version, touchedMaterials.isEmpty() ? null : touchedMaterials, false);
            } else {
                reportService.clearFactsCacheForVersion(version);
            }
        } else if (!deferSideEffects) {
            if (needRulePersist) {
                persistComputedInventoryRules(version, touchedMaterials.isEmpty() ? null : touchedMaterials, webExcelImport);
            } else if (webExcelImport && updated > 0) {
                reportService.clearFactsCacheForVersion(version);
            }
        }

        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("versionNo", version);
        out.put("matched", Integer.valueOf(matched));
        out.put("updated", Integer.valueOf(updated));
        out.put("skipped", Integer.valueOf(skipped));
        out.put("unchanged", Integer.valueOf(unchanged));
        if (excelFileImport || requireExportStamp) {
            out.put("submitted", Integer.valueOf(submitted));
        }
        if (excelFileImport) {
            out.put("skippedForeign", Integer.valueOf(skippedForeign));
        }
        out.put("updatedRows", updatedRowLabels);
        out.put("errors", errors);
        return out;
    }

    private static String formatUpdatedRowLabel(Identity id) {
        if (id == null) {
            return "—";
        }
        String mat = text(id.materialNo);
        String loc = text(id.storageLocation);
        if (mat.isEmpty()) {
            return "—";
        }
        return loc.isEmpty() ? mat : mat + "@" + loc;
    }

    /** 导出时规则仅内存计算；提交后把库内为空的归属/建议/消耗规则落库（与 SAP 导入后 fillMissing 一致）。 */
    private void persistComputedInventoryRules(String version) {
        persistComputedInventoryRules(version, null, false);
    }

    private void persistComputedInventoryRules(String version, Set<String> onlyMaterials) {
        persistComputedInventoryRules(version, onlyMaterials, false);
    }

    private void persistComputedInventoryRules(String version, Set<String> onlyMaterials, boolean webExcelImport) {
        Object lock = VERSION_RULE_PERSIST_LOCKS.computeIfAbsent(version, k -> new Object());
        synchronized (lock) {
            try {
                inventoryRuleService.fillMissingOnImport(version, onlyMaterials);
                if (webExcelImport) {
                    reportService.clearFactsCacheForVersion(version);
                    inventoryRuleService.clearContextCache();
                } else {
                    reportService.clearFactsCache();
                }
            } catch (Exception ex) {
                throw new IllegalStateException("消耗规则落库失败: " + ex.getMessage(), ex);
            }
        }
    }

    private Map<String, Map<String, String>> buildDisplayValueCacheForImport(String version,
                                                                            Map<String, Identity> allowed,
                                                                            List<Map<String, String>> parsedRows) {
        Map<String, Map<String, String>> cache = new LinkedHashMap<String, Map<String, String>>();
        for (Map<String, String> parsed : parsedRows) {
            Identity id = matchImportIdentity(allowed, parsed);
            if (id == null || cache.containsKey(id.rowKey)) {
                continue;
            }
            Map<String, String> vals = loadDisplayValuesForIdentity(version, id);
            if (vals != null) {
                cache.put(id.rowKey, vals);
            }
        }
        return cache;
    }

    /** 网页 Excel 导入：按文件内料号批量加载，避免扫全表。 */
    private Map<String, Map<String, String>> buildWebImportDbCache(String version,
                                                                   List<Map<String, String>> parsedRows) {
        Set<String> materials = new LinkedHashSet<String>();
        for (Map<String, String> parsed : parsedRows) {
            String materialNo = parsedMaterialNo(parsed);
            if (!materialNo.isEmpty()) {
                materials.add(materialNo);
            }
        }
        Map<String, Map<String, String>> cache = new LinkedHashMap<String, Map<String, String>>();
        if (materials.isEmpty()) {
            return cache;
        }
        List<String> materialList = new ArrayList<String>(materials);
        for (int offset = 0; offset < materialList.size(); offset += WEB_IMPORT_IN_BATCH) {
            int end = Math.min(offset + WEB_IMPORT_IN_BATCH, materialList.size());
            List<String> batch = materialList.subList(offset, end);
            StringBuilder sql = new StringBuilder(
                    "SELECT Plant, MaterialNo, StorageLocation, SpecialStock, SpecialStockIndicator, "
                            + "ProjectName, ProjectNo, MaterialBelong, Advice, SharedType, Remark, ConsumeRule, ConsumeRemark, "
                            + "LastSubmitUser "
                            + "FROM dbo.PVA_RdInventory WHERE VersionNo = ? AND MaterialNo IN (");
            List<Object> args = new ArrayList<Object>();
            args.add(version);
            for (int i = 0; i < batch.size(); i++) {
                if (i > 0) {
                    sql.append(", ");
                }
                sql.append("?");
                args.add(batch.get(i));
            }
            sql.append(")");
            List<Map<String, Object>> rows = jdbcTemplate.queryForList(sql.toString(), args.toArray());
            for (Map<String, Object> row : rows) {
                Identity id = Identity.fromRow(row);
                if (cache.containsKey(id.rowKey)) {
                    continue;
                }
                Map<String, String> vals = new LinkedHashMap<String, String>();
                for (String[] item : DISPLAY) {
                    vals.put(item[0], text(row.get(item[0])));
                }
                cache.put(id.rowKey, vals);
            }
        }
        return cache;
    }

    private Map<String, Identity> scopedIdentitiesAsMapForWebImport(String viewer, String version) {
        String restrictMc = viewAllService.inventoryEditRestrictMc(viewer);
        Map<String, Identity> all = loadIdentities(version);
        return filterIdentitiesByMc(viewer, version, all, restrictMc);
    }

    private static boolean hasEditableFieldChanges(Map<String, String> parsed, Map<String, String> dbValues,
                                                   Map<String, String[]> projectLookup) {
        if (dbValues == null) {
            return false;
        }
        return !collectChangedEditableFields(parsed, dbValues, projectLookup).isEmpty();
    }

    /** 页面 Excel 导入：黄列按文件原样落库，含导出时匹配出来、库里仍为空的项目名。 */
    private static Map<String, Object> collectImportedYellowFields(Map<String, String> parsed) {
        Map<String, Object> fields = new LinkedHashMap<String, Object>();
        for (String[] pair : EDITABLE) {
            fields.put(pair[0], parsedValue(parsed, pair[1], pair[0]));
        }
        return fields;
    }

    private static Map<String, Object> collectChangedEditableFields(Map<String, String> parsed,
                                                                    Map<String, String> dbValues,
                                                                    Map<String, String[]> projectLookup) {
        Map<String, Object> fields = new LinkedHashMap<String, Object>();
        boolean snap = hasSnap(parsed);
        for (String[] pair : EDITABLE) {
            String value = parsedValue(parsed, pair[1], pair[0]);
            String dbVal = dbValues == null ? "" : dbValues.get(pair[0]);
            if (dbVal == null) {
                dbVal = "";
            }
            boolean dbBlank = isBlankStoredValue(dbVal);
            boolean needPersistDisplay = dbBlank && !value.isEmpty();
            if (snap) {
                String origin = snapValue(parsed, pair[0]);
                if (!valuesDiffer(value, origin) && !needPersistDisplay) {
                    continue;
                }
                if ("ProjectName".equals(pair[0])) {
                    Map<String, String> baseline = new LinkedHashMap<String, String>();
                    baseline.put("ProjectName", origin);
                    baseline.put("ProjectNo", "");
                    if (!projectNameChangedForImport(value, baseline, projectLookup) && !needPersistDisplay) {
                        continue;
                    }
                    fields.put(pair[0], value);
                    continue;
                }
                fields.put(pair[0], value);
                continue;
            }
            if (value.isEmpty()) {
                continue;
            }
            if ("ProjectName".equals(pair[0])) {
                if (!projectNameChangedForImport(value, dbValues, projectLookup) && !needPersistDisplay) {
                    continue;
                }
                fields.put(pair[0], value);
                continue;
            }
            if (!valuesDiffer(value, dbVal) && !needPersistDisplay) {
                continue;
            }
            fields.put(pair[0], value);
        }
        return fields;
    }

    /**
     * Excel 宏 import-json：无 __hasSnap，黄列仅在 JSON 里出现即表示相对导出快照有改动，须落库。
     */
    private static Map<String, Object> collectMacroImportFields(Map<String, String> parsed,
                                                                Map<String, String> dbValues,
                                                                Map<String, String[]> projectLookup) {
        Map<String, Object> fields = new LinkedHashMap<String, Object>();
        for (String[] pair : EDITABLE) {
            if (!parsedContainsEditable(parsed, pair[0], pair[1])) {
                continue;
            }
            String value = parsedValue(parsed, pair[1], pair[0]);
            String dbVal = dbValues == null ? "" : dbValues.get(pair[0]);
            if (dbVal == null) {
                dbVal = "";
            }
            if ("ProjectName".equals(pair[0])) {
                if (!projectNameChangedForImport(value, dbValues, projectLookup) && !isBlankStoredValue(dbVal)) {
                    continue;
                }
                fields.put(pair[0], value);
                continue;
            }
            if (!valuesDiffer(value, dbVal) && !isBlankStoredValue(dbVal)) {
                continue;
            }
            fields.put(pair[0], value);
        }
        return fields;
    }

    private static boolean parsedContainsEditable(Map<String, String> parsed, String fieldKey, String headerKey) {
        return parsed != null && (parsed.containsKey(fieldKey) || parsed.containsKey(headerKey));
    }

    /** 库内尚未保存（NULL/空/NA），但页面或 Excel 已有展示值，提交时须落库。 */
    static boolean isBlankStoredValue(String value) {
        if (value == null) {
            return true;
        }
        String t = value.trim();
        return t.isEmpty() || "NA".equalsIgnoreCase(t);
    }

    private static Map<String, String> snapProjectBaseline(String snapProject) {
        Map<String, String> baseline = new LinkedHashMap<String, String>();
        baseline.put("ProjectName", snapProject == null ? "" : snapProject);
        baseline.put("ProjectNo", "");
        return baseline;
    }

    /** 网页/提交全部：按项目清单解析后比对项目号，避免「TEST」与长项目名误判为未改。 */
    private static boolean projectNameChangedForImport(String parsedProjectName, Map<String, String> dbValues,
                                                       Map<String, String[]> projectLookup) {
        if (dbValues == null) {
            return true;
        }
        String[] newResolved = resolveProjectForImport("", parsedProjectName, projectLookup);
        String[] oldResolved = resolveProjectForImport(
                text(dbValues.get("ProjectNo")), text(dbValues.get("ProjectName")), projectLookup);
        String newNo = text(newResolved[1]);
        String newName = text(newResolved[0]);
        String oldNo = text(oldResolved[1]);
        String oldName = text(oldResolved[0]);
        if (!newNo.isEmpty() && !oldNo.isEmpty()) {
            return !newNo.equalsIgnoreCase(oldNo);
        }
        return valuesDiffer(newName, oldName);
    }

    private static String[] resolveProjectForImport(String projectNo, String projectName,
                                                    Map<String, String[]> projectLookup) {
        if (projectLookup != null && !projectLookup.isEmpty()) {
            String[] hit = lookupProjectList(projectLookup, projectNo, projectName);
            if (hit == null && !text(projectNo).isEmpty()) {
                hit = lookupProjectList(projectLookup, projectNo, projectNo);
            }
            if (hit != null) {
                return hit;
            }
        }
        return new String[]{text(projectName), text(projectNo)};
    }

    private static boolean needsRulePersist(Map<String, Object> fields) {
        if (fields == null || fields.isEmpty()) {
            return false;
        }
        if (fields.containsKey("ProjectName")) {
            return true;
        }
        for (String col : Arrays.asList("MaterialBelong", "Advice", "SharedType", "Remark", "ConsumeRule", "ConsumeRemark")) {
            if (fields.containsKey(col)) {
                return true;
            }
        }
        return false;
    }

    /** 页面 Excel：黄列一次批量落库。返回相对导出快照真正改过的行数。 */
    private int applyExcelImportsBatched(String viewer, String version, List<Map<String, Object>> pendingUpdates,
                                         String restrictMc, Map<String, String[]> projectLookup,
                                         List<PendingMcTransfer> mcTransfers, List<String> errors,
                                         List<String> updatedRowLabels) {
        if (pendingUpdates == null || pendingUpdates.isEmpty()) {
            return 0;
        }
        java.sql.Timestamp submitAt = jdbcTemplate.queryForObject("SELECT SYSDATETIME()", java.sql.Timestamp.class);
        String auditUser = viewer == null ? "" : viewer.trim();
        if (auditUser.isEmpty()) {
            auditUser = null;
        }
        final String sql = "UPDATE dbo.PVA_RdInventory SET "
                + "ProjectName = ?, ProjectNo = ?, "
                + "ProjectManual = CASE WHEN ? = 1 THEN 1 ELSE ProjectManual END, "
                + "MaterialBelong = ?, Advice = ?, SharedType = ?, Remark = ?, ConsumeRule = ?, ConsumeRemark = ?, "
                + "ConsumeManual = 1, LastSubmitUser = ?, LastSubmitTime = ?, UpdatedFlag = N'Y' "
                + "WHERE VersionNo = ? "
                + "AND LTRIM(RTRIM(ISNULL(Plant, N''))) = ? "
                + "AND LTRIM(RTRIM(ISNULL(MaterialNo, N''))) = ? "
                + "AND LTRIM(RTRIM(ISNULL(StorageLocation, N''))) = ? "
                + "AND LTRIM(RTRIM(ISNULL(SpecialStock, N''))) = ? "
                + "AND LTRIM(RTRIM(ISNULL(SpecialStockIndicator, N''))) = ?";
        List<Object[]> batch = new ArrayList<Object[]>();
        int changed = 0;
        for (Map<String, Object> pending : pendingUpdates) {
            int index = ((Integer) pending.get("index")).intValue();
            Identity id = (Identity) pending.get("id");
            try {
                @SuppressWarnings("unchecked")
                Map<String, Object> fields = (Map<String, Object>) pending.get("fields");
                assertRowAllowed(viewer, version, id, restrictMc);
                Map<String, String> editable = normalizeEditable(fields);
                String fileProject = editable.get("ProjectName");
                if (fileProject == null) {
                    fileProject = "";
                }
                boolean sameAsExportedProject = !projectNameChangedForImport(fileProject,
                        snapProjectBaseline(text(pending.get("snapProject"))), projectLookup);
                String[] resolved = resolveProject("", fileProject, projectLookup);
                String projectName = resolved[0];
                String projectNo = text(resolved[1]);
                boolean projectChanged = valuesDiffer(projectName, id.projectName)
                        || valuesDiffer(projectNo, id.projectNo);
                if (projectChanged && !isEmptyProject(id.projectNo, id.projectName)
                        && !viewerHoldsCurrentProjectMc(viewer, id)) {
                    throw new IllegalArgumentException("仅该项目当前所属 MC 或 PC 可修改项目，请重新导出后再提交");
                }
                batch.add(new Object[]{
                        blankToNull(projectName), blankToNull(projectNo),
                        Integer.valueOf(projectChanged ? 1 : 0),
                        blankToNull(editable.get("MaterialBelong")),
                        blankToNull(editable.get("Advice")),
                        blankToNull(editable.get("SharedType")),
                        blankToNull(editable.get("Remark")),
                        blankToNull(editable.get("ConsumeRule")),
                        blankToNull(editable.get("ConsumeRemark")),
                        auditUser, submitAt, version,
                        id.plant, id.materialNo, id.storageLocation, id.specialStock, id.specialStockIndicator
                });
                if (Boolean.TRUE.equals(pending.get("countChange"))) {
                    changed++;
                    updatedRowLabels.add(formatUpdatedRowLabel(id));
                }
                if (projectChanged && !sameAsExportedProject) {
                    Map<String, String> oldProject = loadProjectInfo(id.projectNo, id.projectName);
                    Map<String, String> info = loadProjectInfo(projectNo, projectName);
                    PendingMcTransfer transfer = new PendingMcTransfer();
                    transfer.submitUser = auditUser == null ? "" : auditUser;
                    transfer.materialNo = id.materialNo;
                    transfer.projectNo = info.get("projectNo");
                    transfer.projectName = info.get("projectName");
                    transfer.oldPc = text(oldProject.get("pc"));
                    transfer.pc = info.get("pc");
                    transfer.oldMc = text(oldProject.get("mc"));
                    transfer.newMc = text(info.get("mc"));
                    transfer.stockKind = loadInventoryStockKind(version, id);
                    mcTransfers.add(transfer);
                }
            } catch (Exception ex) {
                errors.add("第 " + (index + 2) + " 行: " + ex.getMessage());
            }
        }
        if (!batch.isEmpty()) {
            jdbcTemplate.batchUpdate(sql, batch);
        }
        return changed;
    }

    /**
     * 宏只送「相对快照有改动的黄列」；同行若库内仍空但导出展示有值（如往月备注），一并补写，避免只改项目时备注丢失。
     */
    private void mergeMacroExportDisplayGaps(String version, List<Map<String, Object>> pendingUpdates,
                                             Map<String, Map<String, String>> dbCache) {
        List<Map<String, Object>> rawRows = loadInventoryRowsForPendingUpdates(version, pendingUpdates);
        if (rawRows.isEmpty()) {
            return;
        }
        Map<String, Map<String, String>> rawEditableByKey = new LinkedHashMap<String, Map<String, String>>();
        for (Map<String, Object> row : rawRows) {
            Identity id = Identity.fromRow(row);
            rawEditableByKey.put(id.rowKey, snapshotEditableDbColumns(row));
        }
        reportService.enrichInventoryEditRowMaps(rawRows, version, true);
        Map<String, Map<String, Object>> enrichedByKey = new LinkedHashMap<String, Map<String, Object>>();
        for (Map<String, Object> row : rawRows) {
            enrichedByKey.put(Identity.fromRow(row).rowKey, row);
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
            if (rawDb == null && dbCache != null) {
                rawDb = dbCache.get(id.rowKey);
            }
            if (rawDb == null) {
                rawDb = snapshotEditableDbColumns(enriched);
            }
            @SuppressWarnings("unchecked")
            Map<String, Object> fields = (Map<String, Object>) pending.get("fields");
            Map<String, Object> gap = buildDisplayPersistFields(rawDb, enriched);
            for (Map.Entry<String, Object> entry : gap.entrySet()) {
                fields.putIfAbsent(entry.getKey(), entry.getValue());
            }
        }
    }

    private List<Map<String, Object>> loadInventoryRowsForPendingUpdates(String version,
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
        List<String> materialList = new ArrayList<String>(materials);
        for (int offset = 0; offset < materialList.size(); offset += WEB_IMPORT_IN_BATCH) {
            int end = Math.min(offset + WEB_IMPORT_IN_BATCH, materialList.size());
            List<String> batch = materialList.subList(offset, end);
            StringBuilder sql = new StringBuilder("SELECT * FROM dbo.PVA_RdInventory WITH (NOLOCK) WHERE VersionNo = ? AND MaterialNo IN (");
            List<Object> args = new ArrayList<Object>();
            args.add(version);
            for (int i = 0; i < batch.size(); i++) {
                if (i > 0) {
                    sql.append(", ");
                }
                sql.append("?");
                args.add(batch.get(i));
            }
            sql.append(")");
            for (Map<String, Object> row : jdbcTemplate.queryForList(sql.toString(), args.toArray())) {
                Identity id = Identity.fromRow(row);
                if (wantKeys.contains(id.rowKey)) {
                    out.add(new LinkedHashMap<String, Object>(row));
                }
            }
        }
        return out;
    }

    /** Excel 宏：仅更新 JSON 中出现的黄列，批次末统一刷规则/缓存。 */
    private int applyMacroExportImportsBatched(String viewer, String version, List<Map<String, Object>> pendingUpdates,
                                               String restrictMc, Map<String, String[]> projectLookup,
                                               List<PendingMcTransfer> mcTransfers, List<String> errors,
                                               List<String> updatedRowLabels) {
        if (pendingUpdates == null || pendingUpdates.isEmpty()) {
            return 0;
        }
        int changed = 0;
        for (Map<String, Object> pending : pendingUpdates) {
            int index = ((Integer) pending.get("index")).intValue();
            Identity id = (Identity) pending.get("id");
            @SuppressWarnings("unchecked")
            Map<String, Object> fields = (Map<String, Object>) pending.get("fields");
            try {
                applyWebImportRowUpdate(viewer, version, id, fields, restrictMc, projectLookup, mcTransfers,
                        false, text(pending.get("snapProject")), true);
                changed++;
                updatedRowLabels.add(formatUpdatedRowLabel(id));
            } catch (Exception ex) {
                errors.add("第 " + (index + 2) + " 行: " + ex.getMessage());
            }
        }
        return changed;
    }

    private boolean applyWebImportRowUpdate(String viewer, String version, Identity id, Map<String, Object> fields,
                                         String restrictMc, Map<String, String[]> projectLookup,
                                         List<PendingMcTransfer> mcTransfers, boolean excelFileImport,
                                         String snapProject) {
        return applyWebImportRowUpdate(viewer, version, id, fields, restrictMc, projectLookup, mcTransfers,
                excelFileImport, snapProject, true);
    }

    private boolean applyWebImportRowUpdate(String viewer, String version, Identity id, Map<String, Object> fields,
                                         String restrictMc, Map<String, String[]> projectLookup,
                                         List<PendingMcTransfer> mcTransfers, boolean excelFileImport,
                                         String snapProject, boolean enforceProjectListCheck) {
        assertRowAllowed(viewer, version, id, restrictMc);
        Map<String, String> editable = normalizeEditable(fields);
        if (editable.isEmpty()) {
            return false;
        }
        if (enforceProjectListCheck && editable.containsKey("ProjectName")) {
            String err = PvaProjectListLookupUtil.validateKnownProjectName(
                    editable.get("ProjectName"), projectLookup);
            if (err != null) {
                throw new IllegalArgumentException(err);
            }
        }

        String projectName = editable.get("ProjectName");
        String projectNo = null;
        boolean projectChanged = false;
        String oldMc = "";
        String oldPc = "";
        boolean sameAsExportedProject = excelFileImport
                && !projectNameChangedForImport(projectName == null ? "" : projectName,
                snapProjectBaseline(snapProject), projectLookup);
        if (editable.containsKey("ProjectName")) {
            String[] resolved = resolveProject("", projectName == null ? "" : projectName, projectLookup);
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
                editable.put("ProjectNo", text(projectNo));
            } else {
                editable.remove("ProjectName");
            }
        }

        boolean consumeChanged = false;
        for (String col : Arrays.asList("MaterialBelong", "Advice", "SharedType", "Remark", "ConsumeRule", "ConsumeRemark")) {
            if (editable.containsKey(col)) {
                consumeChanged = true;
                break;
            }
        }
        if (editable.isEmpty()) {
            return false;
        }

        List<String> sets = new ArrayList<String>();
        List<Object> args = new ArrayList<Object>();
        for (Map.Entry<String, String> entry : editable.entrySet()) {
            sets.add(entry.getKey() + " = ?");
            args.add(blankToNull(entry.getValue()));
        }
        if (projectChanged) {
            sets.add("ProjectManual = ?");
            args.add(Integer.valueOf(1));
            if (!isEmptyProject(id.projectNo, id.projectName) && !viewerHoldsCurrentProjectMc(viewer, id)) {
                throw new IllegalArgumentException("仅该项目当前所属 MC 或 PC 可修改项目，请重新导出后再提交");
            }
        }
        if (consumeChanged) {
            sets.add("ConsumeManual = ?");
            args.add(Integer.valueOf(1));
        }
        appendSubmitAudit(sets, args, viewer);

        StringBuilder sql = new StringBuilder("UPDATE dbo.PVA_RdInventory SET ");
        for (int i = 0; i < sets.size(); i++) {
            if (i > 0) {
                sql.append(", ");
            }
            sql.append(sets.get(i));
        }
        sql.append(" WHERE VersionNo = ?");
        args.add(version);
        appendIdentityWhere(sql, args, id);

        int count = jdbcTemplate.update(sql.toString(), args.toArray());
        if (count <= 0) {
            throw new IllegalArgumentException("禁止新增行（仅允许 UPDATE 已存在的库存行）");
        }
        if (projectChanged && !sameAsExportedProject) {
            Map<String, String> oldProject = loadProjectInfo(id.projectNo, id.projectName);
            oldMc = text(oldProject.get("mc"));
            oldPc = text(oldProject.get("pc"));
            Map<String, String> info = loadProjectInfo(projectNo, projectName);
            String newMc = text(info.get("mc"));
            PendingMcTransfer transfer = new PendingMcTransfer();
            transfer.submitUser = viewer == null ? "" : viewer.trim();
            transfer.materialNo = id.materialNo;
            transfer.projectNo = info.get("projectNo");
            transfer.projectName = info.get("projectName");
            transfer.oldPc = oldPc;
            transfer.pc = info.get("pc");
            transfer.oldMc = oldMc;
            transfer.newMc = newMc;
            transfer.stockKind = loadInventoryStockKind(version, id);
            mcTransfers.add(transfer);
        }
        return true;
    }

    private Map<String, Map<String, String>> buildEnrichedEditableDbCache(String version, List<Identity> ids) {
        Map<String, Map<String, String>> cache = new LinkedHashMap<String, Map<String, String>>();
        if (ids == null || ids.isEmpty()) {
            return cache;
        }
        List<Map<String, Object>> rowMaps = new ArrayList<Map<String, Object>>();
        for (Identity id : ids) {
            Map<String, Object> row = loadRawInventoryRowMap(version, id);
            if (row != null) {
                rowMaps.add(row);
            }
        }
        if (!rowMaps.isEmpty()) {
            reportService.enrichInventoryEditRowMaps(rowMaps, version, false);
        }
        for (Map<String, Object> row : rowMaps) {
            Identity id = inventoryIdentityFromRow(row);
            Map<String, String> vals = new LinkedHashMap<String, String>();
            for (String[] pair : EDITABLE) {
                vals.put(pair[0], text(first(row, pair[0], pair[1])));
            }
            cache.put(id.rowKey, vals);
        }
        return cache;
    }

    private Map<String, Object> loadRawInventoryRowMap(String version, Identity id) {
        if (id == null) {
            return null;
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT TOP 1 * FROM dbo.PVA_RdInventory WHERE VersionNo = ?"
                        + " AND LTRIM(RTRIM(ISNULL(Plant, N''))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(MaterialNo, N''))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(StorageLocation, N''))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(SpecialStock, N''))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(SpecialStockIndicator, N''))) = ?",
                version, id.plant, id.materialNo, id.storageLocation, id.specialStock, id.specialStockIndicator);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private static boolean parsedContainsEditableYellow(Map<String, String> parsed) {
        if (parsed == null || parsed.isEmpty()) {
            return false;
        }
        for (String[] pair : EDITABLE) {
            if (parsed.containsKey(pair[0]) || parsed.containsKey(pair[1])) {
                return true;
            }
        }
        return parsed.containsKey("OriginProjectName");
    }

    private void stampInventoryRowSubmitted(String viewer, String version, Identity id) {
        assertRowAllowed(viewer, version, id, viewAllService.inventoryEditRestrictMc(viewer));
        String user = viewer == null ? "" : viewer.trim();
        List<String> sets = new ArrayList<String>();
        List<Object> args = new ArrayList<Object>();
        appendSubmitAudit(sets, args, viewer);
        StringBuilder sql = new StringBuilder("UPDATE dbo.PVA_RdInventory SET ");
        for (int i = 0; i < sets.size(); i++) {
            if (i > 0) {
                sql.append(", ");
            }
            sql.append(sets.get(i));
        }
        sql.append(" WHERE VersionNo = ?");
        args.add(version);
        appendIdentityWhere(sql, args, id);
        int count = jdbcTemplate.update(sql.toString(), args.toArray());
        if (count <= 0) {
            throw new IllegalArgumentException("找不到可更新的库存行");
        }
    }

    private static final class PendingMcTransfer {
        private String submitUser;
        private String materialNo;
        private String projectNo;
        private String projectName;
        private String oldPc;
        private String pc;
        private String oldMc;
        private String newMc;
        private String stockKind;
    }

    /** 仅在 import 事务成功 commit 后再推飞书，避免整批回滚却误发通知。 */
    private void scheduleMcTransferNotifiesAfterCommit(String viewer, String version,
                                                       List<PendingMcTransfer> transfers,
                                                       boolean debounceForExcelImport) {
        if (transfers == null || transfers.isEmpty()) {
            return;
        }
        final List<PendingMcTransfer> copy = new ArrayList<PendingMcTransfer>(transfers);
        final String who = viewer == null ? "" : viewer.trim();
        final String ver = version == null ? "" : version.trim();
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            flushMcTransferNotifies(who, ver, copy, debounceForExcelImport);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                flushMcTransferNotifies(who, ver, copy, debounceForExcelImport);
            }
        });
    }

    private void flushMcTransferNotifies(String viewer, String version, List<PendingMcTransfer> transfers,
                                         boolean debounceForExcelImport) {
        if (transfers == null || transfers.isEmpty()) {
            return;
        }
        List<PvaInventoryProjectNotifyService.McTransferItem> items =
                new ArrayList<PvaInventoryProjectNotifyService.McTransferItem>();
        String submitter = "";
        for (PendingMcTransfer transfer : transfers) {
            if (transfer == null) {
                continue;
            }
            PvaInventoryProjectNotifyService.McTransferItem item =
                    new PvaInventoryProjectNotifyService.McTransferItem();
            item.submitUser = transfer.submitUser;
            item.materialNo = transfer.materialNo;
            item.projectNo = transfer.projectNo;
            item.projectName = transfer.projectName;
            item.oldPc = transfer.oldPc;
            item.pc = transfer.pc;
            item.oldMc = transfer.oldMc;
            item.newMc = transfer.newMc;
            item.stockKind = transfer.stockKind;
            item.opo = false;
            items.add(item);
            if (submitter.isEmpty() && transfer.submitUser != null && !transfer.submitUser.trim().isEmpty()) {
                submitter = transfer.submitUser.trim();
            }
        }
        if (debounceForExcelImport) {
            mcNotifyDebouncer.enqueue(viewer, version, submitter, items);
        } else {
            mcNotifyDebouncer.flushNow(submitter, items);
        }
    }

    private Map<String, Map<String, String>> buildDisplayValueCache(String viewer, String version,
                                                                    Map<String, Identity> allowed,
                                                                    Map<String, Identity> identities) {
        Map<String, Map<String, String>> cache = new LinkedHashMap<String, Map<String, String>>();
        List<Map<String, Object>> rows = reportService.queryInventoryEditRows(viewer, version, false);
        for (Map<String, Object> row : rows) {
            Identity id = matchIdentity(identities, row);
            if (id == null || !allowed.containsKey(id.rowKey)) {
                continue;
            }
            Map<String, String> vals = new LinkedHashMap<String, String>();
            for (String[] item : DISPLAY) {
                vals.put(item[0], text(first(row, item[1], item[0])));
            }
            cache.put(id.rowKey, vals);
        }
        for (Identity id : allowed.values()) {
            if (!cache.containsKey(id.rowKey)) {
                Map<String, String> vals = loadDisplayValuesForIdentity(version, id);
                if (vals != null) {
                    cache.put(id.rowKey, vals);
                }
            }
        }
        return cache;
    }

    private Map<String, String> loadDisplayValuesForIdentity(String version, Identity id) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT TOP 1 * FROM dbo.PVA_RdInventory WHERE VersionNo = ?"
                        + " AND LTRIM(RTRIM(ISNULL(Plant, N''))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(MaterialNo, N''))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(StorageLocation, N''))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(SpecialStock, N''))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(SpecialStockIndicator, N''))) = ?",
                version, id.plant, id.materialNo, id.storageLocation, id.specialStock, id.specialStockIndicator);
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, String> vals = new LinkedHashMap<String, String>();
        Map<String, Object> row = rows.get(0);
        for (String[] item : DISPLAY) {
            vals.put(item[0], text(row.get(item[0])));
        }
        return vals;
    }

    private String validateImportRow(String viewer, String version, String rowLabel, Map<String, String> parsed,
                                     Identity id, Map<String, String> dbValues, boolean requireExportStamp) {
        return validateImportRow(viewer, version, rowLabel, parsed, id, dbValues, requireExportStamp, false);
    }

    private String validateImportRow(String viewer, String version, String rowLabel, Map<String, String> parsed,
                                     Identity id, Map<String, String> dbValues, boolean requireExportStamp,
                                     boolean excelFileImport) {
        String plant = parsedPlant(parsed);
        String materialNo = parsedMaterialNo(parsed);
        String location = parsedLocation(parsed);
        if (plant.isEmpty() || materialNo.isEmpty() || location.isEmpty()) {
            return rowLabel + "：工厂/物料号/仓库不能为空（禁止新增行）";
        }
        if (id == null) {
            if (excelFileImport) {
                return rowLabel + "：无法按工厂/物料号/仓库/数量匹配到库存行（不按项目名匹配，禁止新增行）";
            }
            return rowLabel + "：无法匹配已有库存行（禁止新增行；请重新导出后再提交）";
        }
        if (requireExportStamp && !isExportStamped(viewer, version, id)) {
            return rowLabel + "：禁止新增行（不在本次导出范围内，请重新导出）";
        }
        Identity checkId = id;
        if (requireExportStamp) {
            Identity fresh = reloadIdentityFromDb(version, id);
            if (fresh == null) {
                return rowLabel + "：无法加载库存行数据，请重新导出后再提交";
            }
            checkId = fresh;
        }
        String restrictMc = viewAllService.inventoryEditRestrictMc(viewer);
        try {
            assertRowAllowed(viewer, version, checkId, restrictMc);
        } catch (IllegalArgumentException ex) {
            return rowLabel + "：" + ex.getMessage();
        }
        if (dbValues == null && requireExportStamp) {
            dbValues = loadDisplayValuesForIdentity(version, checkId);
        }
        if (dbValues == null) {
            if (requireExportStamp) {
                return rowLabel + "：无法加载库存行数据，请重新导出后再提交";
            }
            if (id != null) {
                dbValues = Collections.emptyMap();
            } else {
                return rowLabel + "：禁止新增行（仅允许 UPDATE 已存在的库存行，请使用本页导出的 Excel）";
            }
        }
        String keyError = assertSubmitIdentityKeys(parsed, id, rowLabel);
        if (keyError != null) {
            return keyError;
        }
        String projectErr = validateParsedProjectName(parsed, false, null);
        if (projectErr != null) {
            return rowLabel + "：" + projectErr;
        }
        String conflictErr = validateAdviceRuleNotConflict(parsed, dbValues, rowLabel);
        if (conflictErr != null) {
            return conflictErr;
        }
        return validateEditableEnumValues(parsed, rowLabel);
    }

    private String validateParsedProjectName(Map<String, String> parsed, boolean skipDbProjectListCheck) {
        return validateParsedProjectName(parsed, skipDbProjectListCheck, null);
    }

    private String validateParsedProjectName(Map<String, String> parsed, boolean skipDbProjectListCheck,
                                             Map<String, String[]> lookup) {
        if (skipDbProjectListCheck) {
            return null;
        }
        if (parsed == null || parsed.isEmpty()) {
            return null;
        }
        if (!parsed.containsKey("ProjectName") && !parsed.containsKey("项目")) {
            return null;
        }
        String name = parsedValue(parsed, "项目", "ProjectName");
        if (name.isEmpty()) {
            return null;
        }
        Map<String, String[]> map = lookup != null ? lookup : loadProjectListLookupCached();
        return PvaProjectListLookupUtil.validateKnownProjectName(name, map);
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

    /**
     * 提交载荷：库表主键五元组（仅 WHERE）+ 7 个可编辑列（SET）。
     * 导出里其它只读列（物料分类、数量、PM 等）不参与提交、不参与比对。
     */
    private static Map<String, String> filterSubmitImportRow(Map<String, String> parsed) {
        Map<String, String> out = new LinkedHashMap<String, String>();
        if (parsed == null || parsed.isEmpty()) {
            return out;
        }
        copyIfPresent(parsed, out, "工厂", "Plant");
        copyIfPresent(parsed, out, "物料号", "MaterialNo", "物料", "料号", "物料编号");
        copyIfPresent(parsed, out, "仓库", "StorageLocation", "库位");
        copyIfPresent(parsed, out, "数量", "StockQty");
        copyIfPresent(parsed, out, "SpecialStock", "特殊库存");
        copyIfPresent(parsed, out, "SpecialStockIndicator", "特殊库存标识");
        for (String[] pair : EDITABLE) {
            copyIfPresent(parsed, out, pair[1], pair[0]);
        }
        copyIfPresent(parsed, out, "OriginProjectName");
        for (Map.Entry<String, String> entry : parsed.entrySet()) {
            String key = entry.getKey();
            if (key != null && key.startsWith("__")) {
                out.put(key, entry.getValue());
            }
        }
        return out;
    }

    /** 主键只用于定位行；若 Excel 里改了主键字段则拒绝（不允许借提交改工厂/料号等）。 */
    private static String assertSubmitIdentityKeys(Map<String, String> parsed, Identity id, String rowLabel) {
        if (id == null || parsed == null) {
            return null;
        }
        String plant = parsedPlant(parsed);
        if (!plant.isEmpty() && valuesDiffer(plant, id.plant)) {
            return rowLabel + "：禁止对源数据进行改动（工厂）";
        }
        String materialNo = parsedMaterialNo(parsed);
        if (!materialNo.isEmpty() && valuesDiffer(materialNo, id.materialNo)) {
            return rowLabel + "：禁止对源数据进行改动（物料号）";
        }
        String location = parsedLocation(parsed);
        if (!location.isEmpty() && valuesDiffer(location, id.storageLocation)) {
            return rowLabel + "：禁止对源数据进行改动（仓库）";
        }
        String specialStock = parsedValue(parsed, "SpecialStock", "特殊库存");
        if (!specialStock.isEmpty() && valuesDiffer(specialStock, id.specialStock)) {
            return rowLabel + "：禁止对源数据进行改动（SpecialStock）";
        }
        String specialStockInd = parsedValue(parsed, "SpecialStockIndicator", "特殊库存标识");
        if (!specialStockInd.isEmpty() && valuesDiffer(specialStockInd, id.specialStockIndicator)) {
            return rowLabel + "：禁止对源数据进行改动（SpecialStockIndicator）";
        }
        return null;
    }

    private static void copyIfPresent(Map<String, String> from, Map<String, String> to, String... keys) {
        for (String key : keys) {
            if (key == null || key.isEmpty() || !from.containsKey(key)) {
                continue;
            }
            to.put(key, from.get(key));
        }
    }

    private static void assertEditableEnumValues(Map<String, String> editable) {
        if (editable.containsKey("ConsumeRule")) {
            String value = text(editable.get("ConsumeRule"));
            if (!value.isEmpty() && !ALLOWED_CONSUME_RULES.contains(value)) {
                throw new IllegalArgumentException("消耗规则只能填「正常消耗」「缓慢消耗」或「无法消耗」");
            }
        }
    }

    private static void assertAdviceRuleNotConflict(Map<String, String> editable, Map<String, String> dbValues) {
        String advice = mergedAdviceAfterEdit(editable, dbValues);
        String rule = mergedConsumeRuleAfterEdit(editable, dbValues);
        if (PvaInventoryEditableOptions.isAdviceRuleConflict(advice, rule)) {
            throw new IllegalArgumentException(PvaInventoryEditableOptions.ADVICE_RULE_CONFLICT_MSG);
        }
    }

    /** 导入/提交单行：最终合并状态不得为「继续使用 + 无法消耗」。 */
    private static String validateAdviceRuleNotConflict(Map<String, String> parsed, Map<String, String> dbValues,
                                                        String rowLabel) {
        String advice = mergedAdviceAfterParsed(parsed, dbValues);
        String rule = mergedConsumeRuleAfterParsed(parsed, dbValues);
        if (PvaInventoryEditableOptions.isAdviceRuleConflict(advice, rule)) {
            return rowLabel + "：" + PvaInventoryEditableOptions.ADVICE_RULE_CONFLICT_MSG;
        }
        return null;
    }

    private static String mergedAdviceAfterEdit(Map<String, String> editable, Map<String, String> dbValues) {
        if (editable != null && editable.containsKey("Advice")) {
            return text(editable.get("Advice"));
        }
        return text(dbValues == null ? null : dbValues.get("Advice"));
    }

    private static String mergedConsumeRuleAfterEdit(Map<String, String> editable, Map<String, String> dbValues) {
        if (editable != null && editable.containsKey("ConsumeRule")) {
            return text(editable.get("ConsumeRule"));
        }
        return text(dbValues == null ? null : dbValues.get("ConsumeRule"));
    }

    private static String mergedAdviceAfterParsed(Map<String, String> parsed, Map<String, String> dbValues) {
        if (hasParsedValue(parsed, "处理建议", "Advice")) {
            return parsedValue(parsed, "处理建议", "Advice");
        }
        return text(dbValues == null ? null : dbValues.get("Advice"));
    }

    private static String mergedConsumeRuleAfterParsed(Map<String, String> parsed, Map<String, String> dbValues) {
        if (hasParsedValue(parsed, "消耗规则", "ConsumeRule")) {
            return parsedValue(parsed, "消耗规则", "ConsumeRule");
        }
        return text(dbValues == null ? null : dbValues.get("ConsumeRule"));
    }

    /**
     * 提交前批量防呆：
     * <ol>
     *   <li>先拦「本次改出来的」：库内不是矛盾、合并后变成矛盾；</li>
     *   <li>再拦库内历史矛盾：可见范围内仍有未改正的「继续使用 + 无法消耗」则整单拒绝。</li>
     * </ol>
     */
    private void preflightAdviceRuleConflictsForSubmit(String viewer, String version,
                                                         List<Map<String, String>> parsedRows,
                                                         Map<String, Identity> allowed,
                                                         Map<String, String> qtyByKey,
                                                         boolean excelFileImport) {
        List<Identity> scoped = listScopedIdentities(viewer, version);
        Map<String, Map<String, String>> scopeDb = new LinkedHashMap<String, Map<String, String>>();
        for (Identity id : scoped) {
            Map<String, String> vals = loadDisplayValuesForIdentity(version, id);
            scopeDb.put(id.rowKey, vals == null ? Collections.<String, String>emptyMap() : vals);
        }
        Map<String, Map<String, String>> parsedByRowKey = new LinkedHashMap<String, Map<String, String>>();
        List<String> introduced = new ArrayList<String>();
        if (parsedRows != null && allowed != null) {
            for (int i = 0; i < parsedRows.size(); i++) {
                Map<String, String> parsed = filterSubmitImportRow(parsedRows.get(i));
                String materialNo = parsedMaterialNo(parsed);
                if (materialNo.isEmpty()) {
                    continue;
                }
                Identity id = excelFileImport
                        ? matchSourceIdentity(allowed, parsed, qtyByKey)
                        : matchImportIdentity(allowed, parsed);
                if (id == null) {
                    continue;
                }
                Map<String, String> dbValues = scopeDb.get(id.rowKey);
                if (dbValues == null) {
                    dbValues = Collections.emptyMap();
                }
                parsedByRowKey.put(id.rowKey, parsed);
                String advice = mergedAdviceAfterParsed(parsed, dbValues);
                String rule = mergedConsumeRuleAfterParsed(parsed, dbValues);
                if (!PvaInventoryEditableOptions.isAdviceRuleConflict(advice, rule)) {
                    continue;
                }
                String oldAdvice = text(dbValues.get("Advice"));
                String oldRule = text(dbValues.get("ConsumeRule"));
                if (!PvaInventoryEditableOptions.isAdviceRuleConflict(oldAdvice, oldRule)) {
                    String rowLabel = "物料号 " + materialNo;
                    introduced.add(rowLabel + "：" + PvaInventoryEditableOptions.ADVICE_RULE_CONFLICT_MSG);
                }
            }
        }
        if (!introduced.isEmpty()) {
            throw new IllegalArgumentException(formatSubmitValidationErrors(introduced));
        }
        List<String> legacyUnfixed = new ArrayList<String>();
        for (Identity id : scoped) {
            Map<String, String> dbValues = scopeDb.get(id.rowKey);
            if (dbValues == null) {
                dbValues = Collections.emptyMap();
            }
            Map<String, String> parsed = parsedByRowKey.get(id.rowKey);
            String oldAdvice = text(dbValues.get("Advice"));
            String oldRule = text(dbValues.get("ConsumeRule"));
            if (!PvaInventoryEditableOptions.isAdviceRuleConflict(oldAdvice, oldRule)) {
                continue;
            }
            String advice = mergedAdviceAfterParsed(parsed, dbValues);
            String rule = mergedConsumeRuleAfterParsed(parsed, dbValues);
            if (PvaInventoryEditableOptions.isAdviceRuleConflict(advice, rule)) {
                String rowLabel = id.materialNo.isEmpty() ? id.rowKey : ("物料号 " + id.materialNo);
                legacyUnfixed.add(rowLabel);
            }
        }
        if (!legacyUnfixed.isEmpty()) {
            List<String> errors = new ArrayList<String>();
            errors.add(PvaInventoryEditableOptions.ADVICE_RULE_LEGACY_SCOPE_MSG);
            int limit = Math.min(legacyUnfixed.size(), 8);
            for (int i = 0; i < limit; i++) {
                errors.add(legacyUnfixed.get(i));
            }
            if (legacyUnfixed.size() > limit) {
                errors.add("…共 " + legacyUnfixed.size() + " 行");
            }
            throw new IllegalArgumentException(formatSubmitValidationErrors(errors));
        }
    }

    private static boolean hasParsedValue(Map<String, String> parsed, String... keys) {
        if (parsed == null) {
            return false;
        }
        for (String key : keys) {
            if (key != null && !key.isEmpty() && parsed.containsKey(key)) {
                return true;
            }
        }
        return false;
    }

    private static String validateEditableEnumValues(Map<String, String> parsed, String rowLabel) {
        String rule = parsedValue(parsed, "消耗规则", "ConsumeRule");
        if (!rule.isEmpty() && !ALLOWED_CONSUME_RULES.contains(rule)) {
            return rowLabel + "：消耗规则只能填「正常消耗」「缓慢消耗」或「无法消耗」";
        }
        return null;
    }

    /** 网页提交/导入：先校验项目名称等，避免扫全表后再报错。 */
    private void preflightValidateSubmitProjectNames(List<Map<String, String>> parsedRows) {
        if (parsedRows == null || parsedRows.isEmpty()) {
            return;
        }
        Map<String, String[]> lookup = loadProjectListLookupCached();
        List<String> errors = new ArrayList<String>();
        for (int i = 0; i < parsedRows.size(); i++) {
            Map<String, String> parsed = filterSubmitImportRow(parsedRows.get(i));
            String materialNo = parsedMaterialNo(parsed);
            String rowLabel = materialNo.isEmpty() ? ("第 " + (i + 2) + " 行") : ("物料号 " + materialNo);
            String projectErr = validateParsedProjectName(parsed, false, lookup);
            if (projectErr != null) {
                errors.add(rowLabel + "：" + projectErr);
                continue;
            }
            String enumErr = validateEditableEnumValues(parsed, rowLabel);
            if (enumErr != null) {
                errors.add(enumErr);
            }
        }
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException(formatSubmitValidationErrors(errors));
        }
    }

    private static String formatValidationErrors(List<String> errors) {
        return formatValidationErrors(errors, true);
    }

    private static String formatSubmitValidationErrors(List<String> errors) {
        return formatValidationErrors(errors, false);
    }

    private static String formatValidationErrors(List<String> errors, boolean importStyle) {
        StringBuilder sb = new StringBuilder(importStyle ? "导入校验失败：" : "提交校验失败：");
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

    private static boolean valuesDiffer(String left, String right) {
        String a = text(left);
        String b = text(right);
        if (a.equals(b)) {
            return false;
        }
        String na = a.replace(",", "");
        String nb = b.replace(",", "");
        if (na.equals(nb)) {
            return false;
        }
        try {
            double da = Double.parseDouble(na);
            double db = Double.parseDouble(nb);
            return da != db;
        } catch (NumberFormatException ex) {
            return true;
        }
    }

    public Map<String, Object> markAllSubmitted(String viewer, String versionNo) {
        return markAllSubmitted(viewer, versionNo, null);
    }

    /**
     * 网页「提交修改」：仅 payload 行；比对基准与维护列表一致（含往月带出展示）；
     * 黄列落库或仅打提交标，与弹窗「标为已更新」一致。范围含成品/半成品 PC 权限。
     */
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> submitModifiedRows(String viewer, String versionNo, List<Map<String, Object>> rows) {
        assertCanEdit(viewer);
        String version = normalizeVersion(versionNo);
        assertEditableVersion(version);
        if (rows == null || rows.isEmpty()) {
            throw new IllegalArgumentException("没有可提交的修改");
        }
        List<Map<String, String>> parsedRows = new ArrayList<Map<String, String>>();
        for (Map<String, Object> row : rows) {
            Map<String, String> parsed = new LinkedHashMap<String, String>();
            if (row != null) {
                for (Map.Entry<String, Object> entry : row.entrySet()) {
                    parsed.put(entry.getKey(), text(entry.getValue()));
                }
            }
            parsedRows.add(parsed);
        }
        preflightValidateSubmitProjectNames(parsedRows);
        Map<String, Identity> allowed = scopedIdentitiesAsMapForWebImport(viewer, version);
        Map<String, Map<String, String>> rowDbCache = buildWebImportDbCache(version, parsedRows);
        Map<String, String[]> projectLookup = loadProjectListLookupCached();
        List<String> validationErrors = new ArrayList<String>();
        List<Map<String, String>> work = new ArrayList<Map<String, String>>();
        List<Identity> workIds = new ArrayList<Identity>();
        for (int i = 0; i < parsedRows.size(); i++) {
            Map<String, String> parsed = filterSubmitImportRow(parsedRows.get(i));
            String materialNo = parsedMaterialNo(parsed);
            String rowLabel = materialNo.isEmpty() ? ("第 " + (i + 2) + " 行") : ("物料号 " + materialNo);
            Identity id = matchImportIdentity(allowed, parsed);
            Map<String, String> dbValues = id == null ? null : rowDbCache.get(id.rowKey);
            String validationError = validateImportRow(viewer, version, rowLabel, parsed, id,
                    dbValues, false, false);
            if (validationError != null) {
                validationErrors.add(validationError);
                continue;
            }
            work.add(parsed);
            workIds.add(id);
        }
        if (!validationErrors.isEmpty()) {
            throw new IllegalArgumentException(formatSubmitValidationErrors(validationErrors));
        }
        preflightAdviceRuleConflictsForSubmit(viewer, version, parsedRows, allowed, null, false);
        Map<String, Map<String, String>> dbCache = buildEnrichedEditableDbCache(version, workIds);
        String restrictMc = viewAllService.inventoryEditRestrictMc(viewer);
        int updated = 0;
        int flagged = 0;
        List<String> errors = new ArrayList<String>();
        List<String> updatedRowLabels = new ArrayList<String>();
        List<PendingMcTransfer> mcTransfers = new ArrayList<PendingMcTransfer>();
        Set<String> touchedMaterials = new LinkedHashSet<String>();
        for (int i = 0; i < work.size(); i++) {
            Map<String, String> parsed = work.get(i);
            Identity id = workIds.get(i);
            Map<String, String> dbValues = dbCache.get(id.rowKey);
            if (dbValues == null) {
                dbValues = Collections.emptyMap();
            }
            Map<String, Object> fields = collectChangedEditableFields(parsed, dbValues, projectLookup);
            boolean sentYellow = parsedContainsEditableYellow(parsed);
            try {
                boolean wrote = false;
                if (!fields.isEmpty()) {
                    wrote = applyWebImportRowUpdate(viewer, version, id, fields, restrictMc, projectLookup,
                            mcTransfers, false, "");
                    if (wrote) {
                        updated++;
                        if (!id.materialNo.isEmpty()) {
                            touchedMaterials.add(id.materialNo);
                        }
                        updatedRowLabels.add(formatUpdatedRowLabel(id));
                    }
                }
                if (sentYellow && !wrote) {
                    stampInventoryRowSubmitted(viewer, version, id);
                    flagged++;
                    updatedRowLabels.add(formatUpdatedRowLabel(id));
                }
            } catch (Exception ex) {
                errors.add(formatUpdatedRowLabel(id) + "：" + ex.getMessage());
            }
        }
        if (!errors.isEmpty()) {
            throw new IllegalArgumentException(formatSubmitValidationErrors(errors));
        }
        if (updated > 0 && !touchedMaterials.isEmpty()) {
            persistComputedInventoryRules(version, touchedMaterials);
        }
        scheduleMcTransferNotifiesAfterCommit(viewer, version, mcTransfers, false);
        reportService.clearFactsCache();
        mcNotifyDebouncer.flushPending(viewer, version);
        Map<String, Object> importOut = new LinkedHashMap<String, Object>();
        importOut.put("updated", Integer.valueOf(updated));
        importOut.put("flagged", Integer.valueOf(flagged));
        importOut.put("submitted", Integer.valueOf(updated + flagged));
        importOut.put("unchanged", Integer.valueOf(0));
        importOut.put("updatedRows", updatedRowLabels);
        importOut.put("errors", errors);
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("import", importOut);
        out.put("versionNo", version);
        out.put("updated", Integer.valueOf(updated + flagged));
        out.put("submitted", Integer.valueOf(updated + flagged));
        return out;
    }

    public Map<String, Object> markAllSubmitted(String viewer, String versionNo, List<Map<String, Object>> rows) {
        assertCanEdit(viewer);
        String version = normalizeVersion(versionNo);
        assertEditableVersion(version);
        if (rows == null || rows.isEmpty()) {
            preflightAdviceRuleConflictsForSubmit(viewer, version, Collections.<Map<String, String>>emptyList(),
                    scopedIdentitiesAsMap(viewer, version), null, false);
            List<Identity> exported = identitiesFromExportStamp(viewer, version);
            if (exported.isEmpty()) {
                Map<String, Object> out = new LinkedHashMap<String, Object>();
                Map<String, Object> importOut = new LinkedHashMap<String, Object>();
                importOut.put("updated", Integer.valueOf(0));
                importOut.put("unchanged", Integer.valueOf(0));
                importOut.put("updatedRows", new ArrayList<String>());
                importOut.put("errors", new ArrayList<String>());
                out.put("import", importOut);
                out.putAll(markAllSubmittedFlags(viewer, version, listScopedIdentities(viewer, version), false));
                reportService.clearFactsCache();
                mcNotifyDebouncer.flushPending(viewer, version);
                return out;
            }
            int persistedDisplay = persistExportStampDisplayBeforeMark(viewer, version);
            Map<String, Object> stamped = markAllSubmittedFlags(viewer, version, exported, true);
            if (persistedDisplay > 0) {
                stamped.put("persistedDisplay", Integer.valueOf(persistedDisplay));
            }
            mcNotifyDebouncer.flushPending(viewer, version);
            return stamped;
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        Set<String> touchedMaterials = new LinkedHashSet<String>();
        List<Identity> scoped = listScopedIdentities(viewer, version);
        int importUpdated = 0;
        if (rows != null && !rows.isEmpty()) {
            Map<String, Object> importOut = importJsonRows(viewer, versionNo, rows, false, true);
            out.put("import", importOut);
            Object updatedObj = importOut.get("updated");
            if (updatedObj instanceof Number) {
                importUpdated = ((Number) updatedObj).intValue();
            }
            for (Map<String, Object> row : rows) {
                String materialNo = text(row == null ? null : row.get("MaterialNo"));
                if (!materialNo.isEmpty()) {
                    touchedMaterials.add(materialNo);
                }
            }
        }
        out.putAll(markAllSubmittedFlags(viewer, version, scoped, false));
        // 宏「全部提交」：改动已在多批 import-json 落库；此处仅打已提交标记，勿再整表重算规则。
        if (importUpdated > 0) {
            if (touchedMaterials.isEmpty()) {
                for (Identity id : scoped) {
                    if (!id.materialNo.isEmpty()) {
                        touchedMaterials.add(id.materialNo);
                    }
                }
            }
            persistComputedInventoryRules(version, touchedMaterials.isEmpty() ? null : touchedMaterials);
        }
        reportService.clearFactsCache();
        mcNotifyDebouncer.flushPending(viewer, version);
        return out;
    }

    /** Excel「全部提交」只打本次导出记在白名单里的行，不按账号把整版库存标 Y。 */
    private List<Identity> identitiesFromExportStamp(String viewer, String version) {        ensureExportStampTable();
        String mc = viewer == null ? "" : viewer.trim();
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT Plant, MaterialNo, StorageLocation, SpecialStock, SpecialStockIndicator "
                        + "FROM dbo.PVA_InventoryExportStamp WHERE VersionNo = ? AND Mc = ?",
                version, mc);
        List<Identity> out = new ArrayList<Identity>();
        for (Map<String, Object> row : rows) {
            out.add(Identity.fromRow(row));
        }
        return out;
    }

    private static final String INVENTORY_EXPORT_STAMP_JOIN =
            "INNER JOIN dbo.PVA_InventoryExportStamp s WITH (NOLOCK) ON "
                    + "s.VersionNo = r.VersionNo "
                    + "AND LTRIM(RTRIM(ISNULL(s.Plant, N''))) = LTRIM(RTRIM(ISNULL(r.Plant, N''))) "
                    + "AND LTRIM(RTRIM(ISNULL(s.MaterialNo, N''))) = LTRIM(RTRIM(ISNULL(r.MaterialNo, N''))) "
                    + "AND LTRIM(RTRIM(ISNULL(s.StorageLocation, N''))) = LTRIM(RTRIM(ISNULL(r.StorageLocation, N''))) "
                    + "AND LTRIM(RTRIM(ISNULL(s.SpecialStock, N''))) = LTRIM(RTRIM(ISNULL(r.SpecialStock, N''))) "
                    + "AND LTRIM(RTRIM(ISNULL(s.SpecialStockIndicator, N''))) = LTRIM(RTRIM(ISNULL(r.SpecialStockIndicator, N''))) ";

    /**
     * Excel 空 body mark-all：仅本次导出行、尚未提交时，按与导出一致的展示黄列全量同步写库，再打标。
     */
    private int persistExportStampDisplayBeforeMark(String viewer, String version) {
        ensureExportStampTable();
        String mc = viewer == null ? "" : viewer.trim();
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT r.* FROM dbo.PVA_RdInventory r WITH (NOLOCK) "
                        + INVENTORY_EXPORT_STAMP_JOIN
                        + "WHERE r.VersionNo = ? AND s.VersionNo = ? AND s.Mc = ? "
                        + "AND ISNULL(r.ConsumeManual, 0) = 0 "
                        + "AND NULLIF(LTRIM(RTRIM(ISNULL(r.LastSubmitUser, N''))), N'') IS NULL",
                version, version, mc);
        if (rows.isEmpty()) {
            return 0;
        }
        List<Identity> ids = new ArrayList<Identity>(rows.size());
        List<Map<String, String>> rawEditable = new ArrayList<Map<String, String>>(rows.size());
        for (Map<String, Object> row : rows) {
            ids.add(Identity.fromRow(row));
            rawEditable.add(snapshotEditableDbColumns(row));
        }
        reportService.enrichInventoryEditRowMaps(rows, version, true);
        String restrictMc = viewAllService.inventoryEditRestrictMc(viewer);
        Map<String, String[]> projectLookup = loadProjectListLookupCached();
        int persisted = 0;
        for (int i = 0; i < rows.size(); i++) {
            Map<String, Object> fields = buildExportMarkAllYellowFields(rawEditable.get(i), rows.get(i));
            if (fields.isEmpty()) {
                continue;
            }
            try {
                applyExportStampDisplayRowUpdate(viewer, version, ids.get(i), fields, restrictMc, projectLookup);
                persisted++;
            } catch (IllegalArgumentException ignored) {
                // 单行权限/项目校验失败时不阻断其余导出行
            }
        }
        if (persisted > 0) {
            reportService.clearFactsCacheForVersion(version);
        }
        return persisted;
    }

    private static Map<String, String> snapshotEditableDbColumns(Map<String, Object> row) {
        Map<String, String> snap = new LinkedHashMap<String, String>();
        for (String[] pair : EDITABLE) {
            snap.put(pair[0], text(row.get(pair[0])));
        }
        return snap;
    }

    /** 与页面导入一致：库内黄列与导出展示不一致时写入（含导出带出的备注）。 */
    static Map<String, Object> buildExportMarkAllYellowFields(Map<String, String> rawDb, Map<String, Object> enriched) {
        Map<String, Object> fields = new LinkedHashMap<String, Object>();
        for (String[] pair : EDITABLE) {
            String col = pair[0];
            String rawVal = rawDb == null ? "" : rawDb.get(col);
            if (rawVal == null) {
                rawVal = "";
            }
            String displayVal = text(enriched.get(col));
            if (!valuesDiffer(displayVal, rawVal)) {
                continue;
            }
            fields.put(col, displayVal);
        }
        return fields;
    }

    static Map<String, Object> buildDisplayPersistFields(Map<String, String> rawDb, Map<String, Object> enriched) {
        Map<String, Object> fields = new LinkedHashMap<String, Object>();
        for (String[] pair : EDITABLE) {
            String col = pair[0];
            String rawVal = rawDb == null ? "" : rawDb.get(col);
            if (!isBlankStoredValue(rawVal)) {
                continue;
            }
            String displayVal = text(enriched.get(col));
            if (displayVal.isEmpty()) {
                continue;
            }
            fields.put(col, displayVal);
        }
        return fields;
    }

    private void applyExportStampDisplayRowUpdate(String viewer, String version, Identity id,
                                                  Map<String, Object> fields, String restrictMc,
                                                  Map<String, String[]> projectLookup) {
        assertRowAllowed(viewer, version, id, restrictMc);
        Map<String, String> editable = normalizeEditable(fields);
        if (editable.isEmpty()) {
            return;
        }
        String projectName = editable.get("ProjectName");
        String projectNo = null;
        boolean projectChanged = false;
        if (editable.containsKey("ProjectName")) {
            String[] resolved = resolveProject("", projectName == null ? "" : projectName, projectLookup);
            projectName = resolved[0];
            projectNo = resolved[1];
            String dbName = id.projectName == null ? "" : id.projectName;
            String dbNo = id.projectNo == null ? "" : id.projectNo;
            if (valuesDiffer(projectName, dbName) || valuesDiffer(projectNo == null ? "" : projectNo, dbNo)) {
                projectChanged = true;
                editable.put("ProjectName", projectName);
                editable.put("ProjectNo", text(projectNo));
            } else {
                editable.remove("ProjectName");
            }
        }
        boolean consumeChanged = false;
        for (String col : Arrays.asList("MaterialBelong", "Advice", "SharedType", "Remark", "ConsumeRule",
                "ConsumeRemark")) {
            if (editable.containsKey(col)) {
                consumeChanged = true;
                break;
            }
        }
        if (editable.isEmpty()) {
            return;
        }
        List<String> sets = new ArrayList<String>();
        List<Object> args = new ArrayList<Object>();
        for (Map.Entry<String, String> entry : editable.entrySet()) {
            sets.add(entry.getKey() + " = ?");
            args.add(blankToNull(entry.getValue()));
        }
        if (projectChanged) {
            sets.add("ProjectManual = ?");
            args.add(Integer.valueOf(1));
            if (!isEmptyProject(id.projectNo, id.projectName) && !viewerHoldsCurrentProjectMc(viewer, id)) {
                throw new IllegalArgumentException("仅该项目当前所属 MC 或 PC 可修改项目");
            }
        }
        if (consumeChanged) {
            sets.add("ConsumeManual = ?");
            args.add(Integer.valueOf(1));
        }
        StringBuilder sql = new StringBuilder("UPDATE dbo.PVA_RdInventory SET ");
        for (int i = 0; i < sets.size(); i++) {
            if (i > 0) {
                sql.append(", ");
            }
            sql.append(sets.get(i));
        }
        sql.append(" WHERE VersionNo = ?");
        args.add(version);
        appendIdentityWhere(sql, args, id);
        sql.append(" AND ISNULL(ConsumeManual, 0) = 0 "
                + "AND NULLIF(LTRIM(RTRIM(ISNULL(LastSubmitUser, N''))), N'') IS NULL");
        int count = jdbcTemplate.update(sql.toString(), args.toArray());
        if (count <= 0) {
            throw new IllegalArgumentException("无法更新库存行");
        }
    }

    /** 全量账号 Excel「全部提交」：改动已在 import-json 落库，这里一条 SQL 打已提交，避免整表加载后逐行 UPDATE 超时。 */
    private Map<String, Object> markAllSubmittedByVersion(String viewer, String version) {
        String user = viewer == null ? "" : viewer.trim();
        int updated = jdbcTemplate.update(
                "UPDATE dbo.PVA_RdInventory SET LastSubmitUser = ?, LastSubmitTime = GETDATE(), UpdatedFlag = N'Y' "
                        + "WHERE LTRIM(RTRIM(CONVERT(varchar(20), VersionNo))) = ?",
                user.isEmpty() ? null : user, version);
        reportService.clearFactsCache();
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("versionNo", version);
        out.put("mc", user);
        out.put("total", Integer.valueOf(updated));
        out.put("updated", Integer.valueOf(updated));
        out.put("updatedFlag", "Y");
        out.put("lastSubmitUser", user);
        out.put("lastSubmitTime", PvaDateTimes.nowDateTime());
        out.put("errors", new ArrayList<String>());
        mcNotifyDebouncer.flushPending(viewer, version);
        return out;
    }

    /** 与导出/列表同一套 MC 范围，避免「全部提交」误标 700+ 无项目行。 */
    private List<Identity> listScopedIdentities(String viewer, String version) {
        List<Map<String, Object>> rows = reportService.queryInventoryEditRows(viewer, version, false);
        List<Identity> targets = new ArrayList<Identity>();
        Set<String> seen = new HashSet<String>();
        for (Map<String, Object> row : rows) {
            Identity id = inventoryIdentityFromRow(row);
            if (seen.add(id.rowKey)) {
                targets.add(id);
            }
        }
        return targets;
    }

    private Map<String, Identity> scopedIdentitiesAsMap(String viewer, String version) {
        Map<String, Identity> allowed = new LinkedHashMap<String, Identity>();
        for (Identity id : listScopedIdentities(viewer, version)) {
            allowed.put(id.rowKey, id);
        }
        return allowed;
    }

    private Map<String, Object> markAllSubmittedFlags(String viewer, String versionNo) {
        return markAllSubmittedFlags(viewer, normalizeVersion(versionNo),
                listScopedIdentities(viewer, normalizeVersion(versionNo)), true);
    }

    private Map<String, Object> markAllSubmittedFlags(String viewer, String version, List<Identity> targets) {
        return markAllSubmittedFlags(viewer, version, targets, true);
    }

    private Map<String, Object> markAllSubmittedFlags(String viewer, String version, List<Identity> targets,
                                                      boolean clearCache) {
        assertCanEdit(viewer);
        String restrictMc = viewAllService.inventoryEditRestrictMc(viewer);
        if (restrictMc == null && !viewAllService.isInventoryReviewer(viewer)) {
            throw new IllegalArgumentException("当前账号仅可查看，不能上传或修改");
        }
        String user = viewer == null ? "" : viewer.trim();
        int updated = 0;
        List<String> errors = new ArrayList<String>();
        if (!targets.isEmpty()) {
            final String auditSql = "UPDATE dbo.PVA_RdInventory SET LastSubmitUser = ?, LastSubmitTime = GETDATE(), UpdatedFlag = ?"
                    + " WHERE VersionNo = ?"
                    + " AND LTRIM(RTRIM(ISNULL(Plant, N''))) = ?"
                    + " AND LTRIM(RTRIM(ISNULL(MaterialNo, N''))) = ?"
                    + " AND LTRIM(RTRIM(ISNULL(StorageLocation, N''))) = ?"
                    + " AND LTRIM(RTRIM(ISNULL(SpecialStock, N''))) = ?"
                    + " AND LTRIM(RTRIM(ISNULL(SpecialStockIndicator, N''))) = ?";
            final String auditUser = user.isEmpty() ? null : user;
            final int batchSize = 400;
            for (int start = 0; start < targets.size(); start += batchSize) {
                int end = Math.min(start + batchSize, targets.size());
                final List<Identity> chunk = targets.subList(start, end);
                int[] counts = jdbcTemplate.batchUpdate(auditSql,
                        new org.springframework.jdbc.core.BatchPreparedStatementSetter() {
                            @Override
                            public void setValues(java.sql.PreparedStatement ps, int i)
                                    throws java.sql.SQLException {
                                Identity id = chunk.get(i);
                                ps.setString(1, auditUser);
                                ps.setString(2, "Y");
                                ps.setString(3, version);
                                ps.setString(4, id.plant);
                                ps.setString(5, id.materialNo);
                                ps.setString(6, id.storageLocation);
                                ps.setString(7, id.specialStock);
                                ps.setString(8, id.specialStockIndicator);
                            }

                            @Override
                            public int getBatchSize() {
                                return chunk.size();
                            }
                        });
                for (int count : counts) {
                    updated += count;
                }
            }
        }
        if (clearCache) {
            reportService.clearFactsCache();
        }
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("versionNo", version);
        out.put("mc", user);
        out.put("total", Integer.valueOf(targets.size()));
        out.put("updated", Integer.valueOf(updated));
        out.put("updatedFlag", "Y");
        out.put("lastSubmitUser", user);
        out.put("lastSubmitTime", PvaDateTimes.nowDateTime());
        out.put("errors", errors);
        return out;
    }

    public byte[] exportExcel(String viewer, String versionNo) throws Exception {
        return exportExcel(viewer, versionNo, null, null);
    }

    public byte[] exportExcel(String viewer, String versionNo, List<String> rowKeys) throws Exception {
        return exportExcel(viewer, versionNo, rowKeys, null);
    }

    public byte[] exportExcel(String viewer, String versionNo, List<String> rowKeys, String fvAuthToken) throws Exception {
        return exportExcel(viewer, versionNo, rowKeys, null, null, null, fvAuthToken);
    }

    public byte[] exportExcel(String viewer, String versionNo, List<String> rowKeys,
                              Map<String, List<String>> columnFilters, String keyword,
                              List<Map<String, Object>> displayRows,
                              String fvAuthToken) throws Exception {
        String version = normalizeVersion(versionNo);
        // 提交用 xlsm 不含「消耗规则来源」列，与列表同规则即可，避免 applyForExport 额外开销
        List<Map<String, Object>> rows = reportService.queryInventoryEditRows(viewer, version, false);
        if (displayRows != null && !displayRows.isEmpty()) {
            rows = PvaInventoryEditExportFilter.applyDisplayRows(rows, displayRows);
        } else {
            boolean usedUiFilter = columnFilters != null && !columnFilters.isEmpty()
                    || (keyword != null && !keyword.trim().isEmpty());
            if (usedUiFilter) {
                rows = PvaInventoryEditExportFilter.applyColumnFilters(rows, columnFilters);
                rows = PvaInventoryEditExportFilter.applyKeyword(rows, keyword);
            } else if (rowKeys != null && !rowKeys.isEmpty()) {
                rows = filterExportRows(version, rows, rowKeys);
            }
        }
        boolean includeSubmit = isEditableVersion(version);
        if (includeSubmit) {
            recordExportStamps(viewer, version, rows);
        }
        return xlsmExporter.export(viewer, version, rows, includeSubmit, fvAuthToken);
    }

    /** 列表与筛选导出共用，与 OPO identityFromRow 思路一致。 */
    private String inventoryListRowKey(Map<String, Object> row, Map<String, Identity> identities) {
        Identity id = matchIdentity(identities, row);
        if (id != null) {
            return id.rowKey;
        }
        return inventoryIdentityFromRow(row).rowKey;
    }

    private List<Map<String, Object>> filterExportRows(String version,
                                                       List<Map<String, Object>> rows, List<String> rowKeys) {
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
        Map<String, Identity> identities = loadIdentities(version);
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        for (Map<String, Object> row : rows) {
            if (exportRowAllowed(row, allow, identities)) {
                out.add(row);
            }
        }
        return out;
    }

    private boolean exportRowAllowed(Map<String, Object> row, Set<String> allow, Map<String, Identity> identities) {
        String key = inventoryListRowKey(row, identities);
        if (allow.contains(key)) {
            return true;
        }
        Identity fromRow = inventoryIdentityFromRow(row);
        if (allow.contains(fromRow.rowKey)) {
            return true;
        }
        for (String allowed : allow) {
            Identity id = identities.get(allowed);
            if (id != null && rowMatchesIdentity(row, id)) {
                return true;
            }
            try {
                Identity parsed = parseRowKey(allowed);
                if (rowMatchesIdentity(row, parsed)) {
                    return true;
                }
            } catch (IllegalArgumentException ignored) {
                // 非标准 rowKey，忽略
            }
        }
        return false;
    }

    private static boolean rowMatchesIdentity(Map<String, Object> row, Identity id) {
        if (row == null || id == null) {
            return false;
        }
        return text(first(row, "工厂", "Plant")).equals(id.plant)
                && text(first(row, "物料号", "MaterialNo")).equals(id.materialNo)
                && text(first(row, "仓库", "StorageLocation", "库位")).equals(id.storageLocation)
                && text(first(row, "SpecialStock")).equals(id.specialStock)
                && text(first(row, "SpecialStockIndicator")).equals(id.specialStockIndicator);
    }

    /** 导出时写入 MC 白名单，提交仅允许 UPDATE 这些行。 */
    private void recordExportStamps(String viewer, String version, List<Map<String, Object>> rows) {
        ensureExportStampTable();
        String mc = viewer == null ? "" : viewer.trim();
        jdbcTemplate.update("DELETE FROM dbo.PVA_InventoryExportStamp WHERE VersionNo = ? AND Mc = ?", version, mc);
        if (rows == null || rows.isEmpty()) {
            return;
        }
        final String sql = "INSERT INTO dbo.PVA_InventoryExportStamp "
                + "(VersionNo, Mc, Plant, MaterialNo, StorageLocation, SpecialStock, SpecialStockIndicator) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?)";
        List<Object[]> batch = new ArrayList<Object[]>();
        Set<String> seen = new HashSet<String>();
        for (Map<String, Object> row : rows) {
            Identity id = inventoryIdentityFromRow(row);
            if (!seen.add(id.rowKey)) {
                continue;
            }
            batch.add(new Object[]{
                    version, mc, id.plant, id.materialNo, id.storageLocation,
                    id.specialStock, id.specialStockIndicator
            });
        }
        if (!batch.isEmpty()) {
            jdbcTemplate.batchUpdate(sql, batch);
        }
    }

    private void ensureExportStampTable() {
        jdbcTemplate.execute(
                "IF OBJECT_ID(N'dbo.PVA_InventoryExportStamp', N'U') IS NULL "
                        + "CREATE TABLE dbo.PVA_InventoryExportStamp ("
                        + "VersionNo NVARCHAR(20) NOT NULL, "
                        + "Mc NVARCHAR(80) NOT NULL, "
                        + "Plant NVARCHAR(20) NOT NULL, "
                        + "MaterialNo NVARCHAR(50) NOT NULL, "
                        + "StorageLocation NVARCHAR(20) NOT NULL, "
                        + "SpecialStock NVARCHAR(20) NOT NULL CONSTRAINT DF_PVA_InvExportStamp_SpecialStock DEFAULT (N''), "
                        + "SpecialStockIndicator NVARCHAR(10) NOT NULL "
                        + "CONSTRAINT DF_PVA_InvExportStamp_SpecialStockInd DEFAULT (N''), "
                        + "ExportTime DATETIME NOT NULL CONSTRAINT DF_PVA_InvExportStamp_ExportTime DEFAULT (GETDATE()), "
                        + "CONSTRAINT PK_PVA_InventoryExportStamp PRIMARY KEY ("
                        + "VersionNo, Mc, Plant, MaterialNo, StorageLocation, SpecialStock, SpecialStockIndicator))");
    }

    private boolean isExportStamped(String viewer, String version, Identity id) {
        if (id == null) {
            return false;
        }
        ensureExportStampTable();
        String mc = viewer == null ? "" : viewer.trim();
        Integer cnt = jdbcTemplate.queryForObject(
                "SELECT COUNT(1) FROM dbo.PVA_InventoryExportStamp "
                        + "WHERE VersionNo = ? AND Mc = ? "
                        + "AND LTRIM(RTRIM(ISNULL(Plant, N''))) = ? "
                        + "AND LTRIM(RTRIM(ISNULL(MaterialNo, N''))) = ? "
                        + "AND LTRIM(RTRIM(ISNULL(StorageLocation, N''))) = ? "
                        + "AND LTRIM(RTRIM(ISNULL(SpecialStock, N''))) = ? "
                        + "AND LTRIM(RTRIM(ISNULL(SpecialStockIndicator, N''))) = ?",
                Integer.class,
                version, mc, id.plant, id.materialNo, id.storageLocation,
                id.specialStock, id.specialStockIndicator);
        return cnt != null && cnt.intValue() > 0;
    }

    static String buildRowKey(String plant, String materialNo, String storageLocation,
                              String specialStock, String specialStockIndicator) {
        return joinKey(plant, materialNo, storageLocation, specialStock, specialStockIndicator);
    }

    private Map<String, Object> baseMeta(String viewer, String version, String restrictMc,
                                         boolean canEdit, boolean versionEditable) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("versionNo", version);
        out.put("mc", viewer == null ? "" : viewer.trim());
        out.put("viewAll", Boolean.valueOf(restrictMc == null));
        out.put("canEdit", Boolean.valueOf(canEdit));
        out.put("versionEditable", Boolean.valueOf(versionEditable));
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

    /** Excel 文件导入：这一批共用一个提交时间，匹配到的行全部标 Y。不改黄列。 */
    private int stampExcelFileRows(String viewer, String version, List<Identity> rows) {
        if (rows == null || rows.isEmpty()) {
            return 0;
        }
        java.sql.Timestamp submitAt = jdbcTemplate.queryForObject("SELECT SYSDATETIME()", java.sql.Timestamp.class);
        String user = viewer == null ? "" : viewer.trim();
        final String auditUser = user.isEmpty() ? null : user;
        final String auditSql = "UPDATE dbo.PVA_RdInventory SET LastSubmitUser = ?, LastSubmitTime = ?, UpdatedFlag = ?"
                + " WHERE VersionNo = ?"
                + " AND LTRIM(RTRIM(ISNULL(Plant, N''))) = ?"
                + " AND LTRIM(RTRIM(ISNULL(MaterialNo, N''))) = ?"
                + " AND LTRIM(RTRIM(ISNULL(StorageLocation, N''))) = ?"
                + " AND LTRIM(RTRIM(ISNULL(SpecialStock, N''))) = ?"
                + " AND LTRIM(RTRIM(ISNULL(SpecialStockIndicator, N''))) = ?";
        int stamped = 0;
        final int batchSize = 400;
        for (int start = 0; start < rows.size(); start += batchSize) {
            int end = Math.min(start + batchSize, rows.size());
            final List<Identity> chunk = rows.subList(start, end);
            int[] counts = jdbcTemplate.batchUpdate(auditSql,
                    new org.springframework.jdbc.core.BatchPreparedStatementSetter() {
                        @Override
                        public void setValues(java.sql.PreparedStatement ps, int i) throws java.sql.SQLException {
                            Identity id = chunk.get(i);
                            ps.setString(1, auditUser);
                            ps.setTimestamp(2, submitAt);
                            ps.setString(3, "Y");
                            ps.setString(4, version);
                            ps.setString(5, id.plant);
                            ps.setString(6, id.materialNo);
                            ps.setString(7, id.storageLocation);
                            ps.setString(8, id.specialStock);
                            ps.setString(9, id.specialStockIndicator);
                        }

                        @Override
                        public int getBatchSize() {
                            return chunk.size();
                        }
                    });
            for (int count : counts) {
                if (count > 0) {
                    stamped += count;
                } else if (count == java.sql.Statement.SUCCESS_NO_INFO) {
                    stamped++;
                }
            }
        }
        return stamped;
    }

    private void appendSubmitAudit(List<String> sets, List<Object> args, String viewer) {
        String user = viewer == null ? "" : viewer.trim();
        sets.add("LastSubmitUser = ?");
        args.add(user.isEmpty() ? null : user);
        sets.add("LastSubmitTime = GETDATE()");
        sets.add("UpdatedFlag = ?");
        args.add("Y");
    }

    private void assertCanEdit(String viewer) {
        String restrictMc = viewAllService.inventoryEditRestrictMc(viewer);
        if (restrictMc != null && restrictMc.isEmpty()) {
            throw new IllegalArgumentException("未登录，无法更新库存明细");
        }
        if (!viewAllService.canEditInventoryData(viewer)) {
            throw new IllegalArgumentException("当前账号仅可查看，不能上传或修改");
        }
    }

    private void assertEditableVersion(String versionNo) {
        if (!isEditableVersion(versionNo)) {
            throw new IllegalArgumentException("仅当月（"
                    + importService.currentMonthVersion() + "）库存可修改，该版本之前的数据月只读");
        }
    }

    private Identity inventoryIdentityFromRow(Map<String, Object> row) {
        return new Identity(
                text(first(row, "Plant", "工厂")),
                text(first(row, "MaterialNo", "物料号")),
                text(first(row, "StorageLocation", "仓库", "库位")),
                text(first(row, "SpecialStock")),
                text(first(row, "SpecialStockIndicator")),
                text(first(row, "ProjectName", "项目")),
                text(first(row, "ProjectNo", "项目号")));
    }

    private Map<String, Object> mapDisplayRow(Map<String, Object> row) {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("Plant", first(row, "工厂", "Plant"));
        out.put("MaterialNo", first(row, "物料号", "MaterialNo"));
        out.put("MaterialDesc", first(row, "物料描述", "MaterialDesc"));
        out.put("MaterialCategory", first(row, "物料分类", "MaterialCategory"));
        if (isBlank(out.get("MaterialCategory"))) {
            out.put("MaterialCategory", PvaStockKind.of(row));
        }
        out.put("StorageLocation", first(row, "仓库", "StorageLocation", "库位"));
        out.put("StockQty", first(row, "数量", "StockQty"));
        out.put("GroupTotalAmt", first(row, "价值", "GroupTotalAmt", "价值-本月"));
        out.put("ProjectNo", first(row, "项目号", "ProjectNo"));
        out.put("ProjectName", first(row, "项目", "ProjectName"));
        out.put("MaterialBelong", first(row, "物料归属", "MaterialBelong"));
        out.put("Advice", first(row, "处理建议", "Advice"));
        out.put("SharedType", firstNonBlankSharedType(row));
        out.put("Remark", first(row, "备注", "Remark"));
        out.put("ConsumeRule", first(row, "消耗规则", "ConsumeRule"));
        out.put("ConsumeRemark", first(row, "消耗原因备注", "ConsumeRemark"));
        out.put("StrategyFlag", first(row, "是否策略", "StrategyFlag"));
        out.put("Pm", first(row, "PM", "Pm", "Pm2"));
        out.put("Mc", first(row, "MC", "Mc"));
        out.put("Pc", first(row, "PC", "Pc"));
        out.put("LastSubmitUser", first(row, "提交人", "LastSubmitUser"));
        out.put("LastSubmitTime", PvaDateTimes.formatDateTime(first(row, "提交时间", "LastSubmitTime")));
        out.put("UpdatedFlag", first(row, "是否已完成更新", "UpdatedFlag", "已更新"));
        if (isBlank(out.get("StrategyFlag"))) {
            out.put("StrategyFlag", strategyFlag(text(out.get("StorageLocation"))));
        }
        boolean foreignSubmit = isForeignSubmitRow(out);
        out.put("foreignSubmit", Boolean.valueOf(foreignSubmit));
        return out;
    }

    /** 提交人与行上 MC/PC 均不一致：他人改到了当前可见范围。 */
    public static boolean isForeignSubmitRow(Map<String, Object> row) {
        if (row == null) {
            return false;
        }
        String submit = text(first(row, "提交人", "LastSubmitUser"));
        if (submit.isEmpty()) {
            return false;
        }
        if (PvaMcScope.matches(PvaMcScope.rowMc(row), submit)
                || PvaMcScope.matches(PvaMcScope.rowPc(row), submit)) {
            return false;
        }
        String mc = PvaMcScope.rowMc(row);
        String pc = PvaMcScope.rowPc(row);
        return (!mc.isEmpty() && !"NA".equalsIgnoreCase(mc))
                || (!pc.isEmpty() && !"NA".equalsIgnoreCase(pc));
    }

    public static void sortForeignSubmitFirst(List<Map<String, Object>> rows) {
        if (rows == null || rows.size() < 2) {
            return;
        }
        rows.sort((a, b) -> {
            boolean fa = Boolean.TRUE.equals(a.get("foreignSubmit"));
            boolean fb = Boolean.TRUE.equals(b.get("foreignSubmit"));
            if (fa != fb) {
                return fa ? -1 : 1;
            }
            int mat = text(first(a, "MaterialNo", "物料号")).compareToIgnoreCase(
                    text(first(b, "MaterialNo", "物料号")));
            if (mat != 0) {
                return mat;
            }
            return text(first(a, "StorageLocation", "仓库", "库位")).compareToIgnoreCase(
                    text(first(b, "StorageLocation", "仓库", "库位")));
        });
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

    private Map<String, Identity> loadIdentities(String version) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT Plant, MaterialNo, StorageLocation, SpecialStock, SpecialStockIndicator, "
                        + "ProjectName, ProjectNo FROM dbo.PVA_RdInventory WHERE VersionNo = ?",
                version);
        Map<String, Identity> out = new LinkedHashMap<String, Identity>();
        for (Map<String, Object> row : rows) {
            Identity id = Identity.fromRow(row);
            out.put(id.rowKey, id);
        }
        return out;
    }

    private Map<String, Identity> filterIdentitiesByMc(String viewer, String version,
                                                       Map<String, Identity> all, String restrictMc) {
        if (restrictMc == null) {
            return all;
        }
        Set<String> projectKeys = projectKeysOfMc(restrictMc);
        Map<String, String> projectMcLookup = loadProjectMcLookup();
        Map<String, Identity> filtered = new LinkedHashMap<String, Identity>();
        for (Identity id : all.values()) {
            Map<String, Object> probe = new LinkedHashMap<String, Object>();
            probe.put("ProjectNo", id.projectNo);
            probe.put("ProjectName", id.projectName);
            if (!id.projectNo.isEmpty() || !id.projectName.isEmpty()) {
                probe.put("Mc", resolveProjectMc(projectMcLookup, id.projectNo, id.projectName));
                probe.put("MC", probe.get("Mc"));
            }
            if (PvaMcScope.rowAllowed(probe, restrictMc, projectKeys)) {
                filtered.put(id.rowKey, id);
            }
        }
        return filtered;
    }

    private Identity matchIdentity(Map<String, Identity> identities, Map<String, Object> row) {
        String plant = text(first(row, "工厂", "Plant"));
        String materialNo = text(first(row, "物料号", "MaterialNo"));
        String location = text(first(row, "仓库", "StorageLocation", "库位"));
        String projectName = text(first(row, "项目", "ProjectName"));
        String projectNo = text(first(row, "项目号", "ProjectNo"));
        return resolveIdentity(identities, plant, materialNo, location, projectName, projectNo);
    }

    /** 网页导入定位：工厂 + 物料号 + 仓库，重复时再用数量。不用项目名。 */
    private Identity matchSourceIdentity(Map<String, Identity> allowed, Map<String, String> parsed,
                                         Map<String, String> qtyByKey) {
        String plant = parsedPlant(parsed);
        String materialNo = parsedMaterialNo(parsed);
        String location = parsedLocation(parsed);
        if (materialNo.isEmpty() || plant.isEmpty() || location.isEmpty()) {
            return null;
        }
        String specialStock = parsedValue(parsed, "SpecialStock", "特殊库存");
        String specialStockIndicator = parsedValue(parsed, "SpecialStockIndicator", "特殊库存标识");
        String fullKey = joinKey(plant, materialNo, location, specialStock, specialStockIndicator);
        Identity exact = allowed.get(fullKey);
        if (exact != null) {
            return exact;
        }
        List<Identity> candidates = findIdentityCandidates(allowed, plant, materialNo, location);
        if (candidates.size() == 1) {
            return candidates.get(0);
        }
        if (candidates.isEmpty()) {
            return null;
        }
        String qty = parsedValue(parsed, "数量", "StockQty");
        if (!qty.isEmpty() && qtyByKey != null) {
            List<Identity> byQty = new ArrayList<Identity>();
            for (Identity id : candidates) {
                String dbQty = qtyByKey.get(id.rowKey);
                if (dbQty != null && !valuesDiffer(qty, dbQty)) {
                    byQty.add(id);
                }
            }
            if (byQty.size() == 1) {
                return byQty.get(0);
            }
        }
        return null;
    }

    private static boolean hasSnap(Map<String, String> parsed) {
        return parsed != null && "1".equals(parsed.get("__hasSnap"));
    }

    private static String snapValue(Map<String, String> parsed, String field) {
        if (parsed == null || field == null) {
            return "";
        }
        String value = parsed.get("__snap:" + field);
        return value == null ? "" : value;
    }

    /**
     * 他人已提交且库内黄列已不是导出快照时，不把本次 Excel 写回去。
     * 项目列除外：改了项目仍走原来的项目号/MC/PC 自动匹配。
     */
    private static int dropForeignYellow(Map<String, Object> fields, Map<String, String> parsed,
                                         Map<String, String> dbValues, String viewer) {
        if (fields == null || fields.isEmpty() || !hasSnap(parsed) || dbValues == null) {
            return 0;
        }
        String submitter = text(dbValues.get("LastSubmitUser"));
        if (submitter.isEmpty() || submitter.equalsIgnoreCase(text(viewer))) {
            return 0;
        }
        int dropped = 0;
        java.util.Iterator<Map.Entry<String, Object>> it = fields.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Object> entry = it.next();
            if ("ProjectName".equals(entry.getKey())) {
                continue;
            }
            String snap = snapValue(parsed, entry.getKey());
            String dbVal = text(dbValues.get(entry.getKey()));
            String now = text(entry.getValue());
            if (valuesDiffer(dbVal, snap) && valuesDiffer(dbVal, now)) {
                it.remove();
                dropped++;
            }
        }
        return dropped;
    }

    private Identity matchImportIdentity(Map<String, Identity> allowed, Map<String, String> parsed) {
        String plant = parsedPlant(parsed);
        String materialNo = parsedMaterialNo(parsed);
        String location = parsedLocation(parsed);
        if (materialNo.isEmpty() || plant.isEmpty() || location.isEmpty()) {
            return null;
        }
        String specialStock = parsedValue(parsed, "SpecialStock", "特殊库存");
        String specialStockIndicator = parsedValue(parsed, "SpecialStockIndicator", "特殊库存标识");
        String fullKey = joinKey(plant, materialNo, location, specialStock, specialStockIndicator);
        Identity exact = allowed.get(fullKey);
        if (exact != null) {
            return exact;
        }
        List<Identity> candidates = findIdentityCandidates(allowed, plant, materialNo, location);
        if (candidates.size() == 1) {
            return candidates.get(0);
        }
        if (candidates.isEmpty()) {
            return null;
        }
        return pickIdentity(candidates,
                parsedValue(parsed, "项目", "ProjectName"),
                parsedValue(parsed, "项目号", "ProjectNo"));
    }

    private Identity resolveIdentity(Map<String, Identity> identities, String plant, String materialNo,
                                       String location, String projectName, String projectNo) {
        String shortKey = joinKey(plant, materialNo, location, "", "");
        Identity exact = identities.get(shortKey);
        if (exact != null) {
            return exact;
        }
        List<Identity> candidates = findIdentityCandidates(identities, plant, materialNo, location);
        return pickIdentity(candidates, projectName, projectNo);
    }

    private static List<Identity> findIdentityCandidates(Map<String, Identity> identities, String plant,
                                                         String materialNo, String location) {
        List<Identity> candidates = new ArrayList<Identity>();
        for (Identity id : identities.values()) {
            if (!materialNo.equals(id.materialNo) || !location.equals(id.storageLocation)) {
                continue;
            }
            if (plant.isEmpty() || plant.equals(id.plant)) {
                candidates.add(id);
            }
        }
        if (candidates.isEmpty() && !plant.isEmpty()) {
            for (Identity id : identities.values()) {
                if (plant.equals(id.plant) && materialNo.equals(id.materialNo) && location.equals(id.storageLocation)) {
                    candidates.add(id);
                }
            }
        }
        return candidates;
    }

    private static Identity pickIdentity(List<Identity> candidates, String projectName, String projectNo) {
        if (candidates.isEmpty()) {
            return null;
        }
        if (candidates.size() == 1) {
            return candidates.get(0);
        }
        List<Identity> narrowed = new ArrayList<Identity>();
        if (!projectNo.isEmpty()) {
            for (Identity id : candidates) {
                if (projectNo.equals(id.projectNo)) {
                    narrowed.add(id);
                }
            }
            if (narrowed.size() == 1) {
                return narrowed.get(0);
            }
        }
        if (!projectName.isEmpty()) {
            narrowed.clear();
            for (Identity id : candidates) {
                if (projectName.equals(id.projectName)) {
                    narrowed.add(id);
                }
            }
            if (narrowed.size() == 1) {
                return narrowed.get(0);
            }
        }
        return null;
    }

    private Identity reloadIdentityFromDb(String version, Identity id) {
        if (id == null) {
            return null;
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT TOP 1 Plant, MaterialNo, StorageLocation, SpecialStock, SpecialStockIndicator, "
                        + "ProjectName, ProjectNo, ProjectManual FROM dbo.PVA_RdInventory WHERE VersionNo = ?"
                        + " AND LTRIM(RTRIM(ISNULL(Plant, N''))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(MaterialNo, N''))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(StorageLocation, N''))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(SpecialStock, N''))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(SpecialStockIndicator, N''))) = ?",
                version, id.plant, id.materialNo, id.storageLocation, id.specialStock, id.specialStockIndicator);
        if (rows.isEmpty()) {
            return null;
        }
        return Identity.fromRow(rows.get(0));
    }

    private void assertRowAllowed(String viewer, String version, Identity id, String restrictMc) {
        if (restrictMc == null) {
            if (!viewAllService.isInventoryReviewer(viewer)) {
                throw new IllegalArgumentException("当前账号仅可查看，不能上传或修改");
            }
            return;
        }
        if (restrictMc.isEmpty()) {
            throw new IllegalArgumentException("未登录，不能上传或修改");
        }
        if (isEmptyProject(id.projectNo, id.projectName)) {
            Map<String, Object> probe = new LinkedHashMap<String, Object>();
            probe.put("工厂", id.plant);
            probe.put("物料号", id.materialNo);
            probe.put("仓库", id.storageLocation);
            probe.put("ProjectNo", id.projectNo);
            probe.put("ProjectName", id.projectName);
            Set<String> projectKeys = projectKeysOfMc(restrictMc);
            if (!PvaMcScope.rowAllowed(probe, restrictMc, projectKeys)) {
                Map<String, Object> enriched = new LinkedHashMap<String, Object>();
                enriched.put("Plant", id.plant);
                enriched.put("MaterialNo", id.materialNo);
                enriched.put("StorageLocation", id.storageLocation);
                enriched.put("ProjectNo", id.projectNo);
                enriched.put("ProjectName", id.projectName);
                List<Map<String, Object>> one = Arrays.asList(enriched);
                importService.fillInventoryProjectsInMemory(one, version);
                String projectNo = text(first(one.get(0), "ProjectNo", "项目号"));
                String projectName = text(first(one.get(0), "ProjectName", "项目"));
                Map<String, String> info = loadProjectInfo(projectNo, projectName);
                probe.put("MC", info.get("mc"));
                probe.put("Mc", info.get("mc"));
                probe.put("PC", info.get("pc"));
                probe.put("Pc", info.get("pc"));
                if (!PvaMcScope.rowAllowed(probe, restrictMc, projectKeys)) {
                    throw new IllegalArgumentException("无权修改该库存行");
                }
                assertStockRole(restrictMc, version, id, text(info.get("mc")), text(info.get("pc")));
            }
            return;
        }
        if (!viewerHoldsCurrentProjectMc(viewer, id)) {
            throw new IllegalArgumentException("仅该项目当前所属 MC 或 PC 可修改，请重新导出后再提交");
        }
        Map<String, String> project = loadProjectInfo(id.projectNo, id.projectName);
        assertStockRole(restrictMc, version, id, project.get("mc"), project.get("pc"));
    }

    /** 原材料仅项目 MC，成品/半成品仅项目 PC。 */
    private void assertStockRole(String viewer, String version, Identity id, String projectMc, String projectPc) {
        String kind = loadInventoryStockKind(version, id);
        if (PvaMcScope.allowsStockRole(viewer, projectMc, projectPc, kind)) {
            return;
        }
        if (PvaMcScope.isPcStockKind(kind)) {
            throw new IllegalArgumentException("成品/半成品仅该项目 PC 可修改");
        }
        throw new IllegalArgumentException("原材料仅该项目 MC 可修改");
    }

    private String loadInventoryStockKind(String version, Identity id) {
        if (id == null) {
            return PvaStockKind.RAW;
        }
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT TOP 1 MaterialNo, MaterialField, MaterialCategory, MaterialCategoryDesc, MaterialCategory2 "
                        + "FROM dbo.PVA_RdInventory WHERE VersionNo = ?"
                        + " AND LTRIM(RTRIM(ISNULL(Plant, N''))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(MaterialNo, N''))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(StorageLocation, N''))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(SpecialStock, N''))) = ?"
                        + " AND LTRIM(RTRIM(ISNULL(SpecialStockIndicator, N''))) = ?",
                version, id.plant, id.materialNo, id.storageLocation, id.specialStock, id.specialStockIndicator);
        if (rows.isEmpty()) {
            return PvaStockKind.ofPartNo(id.materialNo);
        }
        return PvaStockKind.of(rows.get(0));
    }

    private boolean viewerHoldsCurrentProjectMc(String viewer, Identity id) {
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

    private static boolean isEmptyProject(String projectNo, String projectName) {
        return text(projectNo).isEmpty() && text(projectName).isEmpty();
    }

    private Set<String> projectKeysOfMc(String mc) {
        Set<String> keys = new LinkedHashSet<String>();
        if (mc == null || mc.isEmpty()) {
            return keys;
        }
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
        return keys;
    }

    private static void addProjectKey(Set<String> keys, Object value) {
        if (value == null) {
            return;
        }
        String text = String.valueOf(value).trim();
        if (!text.isEmpty() && !"NA".equalsIgnoreCase(text)) {
            keys.add(text.toUpperCase(Locale.ROOT));
        }
    }

    private Map<String, String> normalizeEditable(Map<String, Object> fields) {
        Map<String, String> byDb = new LinkedHashMap<String, String>();
        Map<String, String> byHeader = new LinkedHashMap<String, String>();
        for (String[] pair : EDITABLE) {
            byDb.put(pair[0].toUpperCase(Locale.ROOT), pair[0]);
            byHeader.put(pair[1], pair[0]);
        }
        Map<String, String> out = new LinkedHashMap<String, String>();
        if (fields == null) {
            return out;
        }
        for (Map.Entry<String, Object> entry : fields.entrySet()) {
            String key = entry.getKey() == null ? "" : entry.getKey().trim();
            if (key.isEmpty() || "_rowKey".equals(key) || "rowKey".equalsIgnoreCase(key)) {
                continue;
            }
            if (IGNORED_IMPORT_HEADERS.contains(key)) {
                continue;
            }
            String db = byDb.get(key.toUpperCase(Locale.ROOT));
            if (db == null) {
                db = byHeader.get(key);
            }
            if (db == null) {
                continue;
            }
            out.put(db, text(entry.getValue()));
        }
        return out;
    }

    private String[] resolveProject(String projectNo, String projectName) {
        return resolveProject(projectNo, projectName, null);
    }

    private String[] resolveProject(String projectNo, String projectName, Map<String, String[]> lookup) {
        if (lookup == null) {
            lookup = loadProjectListLookup();
        }
        String[] hit = lookupProjectList(lookup, projectNo, projectName, !text(projectName).isEmpty());
        if (hit == null && !text(projectNo).isEmpty()) {
            hit = lookupProjectList(lookup, projectNo, projectNo, false);
        }
        if (hit == null) {
            return new String[]{text(projectName), text(projectNo)};
        }
        return hit;
    }

    private Map<String, String> loadProjectMcLookup() {
        Map<String, String> lookup = new LinkedHashMap<String, String>();
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT ProjectNo, ProjectName, ProjectNameMerged, ProjectCode, ProjectAlias, Mc "
                        + "FROM dbo.PVA_ProjectList");
        for (Map<String, Object> row : rows) {
            String mc = text(row.get("Mc"));
            putMcLookup(lookup, text(row.get("ProjectNo")), mc);
            putMcLookup(lookup, text(row.get("ProjectName")), mc);
            putMcLookup(lookup, text(row.get("ProjectNameMerged")), mc);
            putMcLookup(lookup, text(row.get("ProjectCode")), mc);
            putMcLookup(lookup, text(row.get("ProjectAlias")), mc);
        }
        return lookup;
    }

    private static void putMcLookup(Map<String, String> lookup, String key, String mc) {
        if (key == null || key.isEmpty() || "NA".equalsIgnoreCase(key)) {
            return;
        }
        lookup.putIfAbsent(key.toUpperCase(Locale.ROOT), mc);
    }

    private static String resolveProjectMc(Map<String, String> lookup, String projectNo, String projectName) {
        String byNo = lookup.get(text(projectNo).toUpperCase(Locale.ROOT));
        if (byNo != null) {
            return byNo;
        }
        String byName = lookup.get(text(projectName).toUpperCase(Locale.ROOT));
        return byName == null ? "" : byName;
    }

    private Map<String, String> loadProjectInfo(String projectNo, String projectName) {
        List<Map<String, Object>> rows = jdbcTemplate.queryForList(
                "SELECT TOP 1 ProjectNo, ProjectName, Phase, Pm2, Pdm, Pdm2, Mc, Pc "
                        + "FROM dbo.PVA_ProjectList "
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
            out.put("projectNo", text(projectNo));
            out.put("projectName", text(projectName));
            out.put("phase", "");
            out.put("pm", "");
            out.put("mc", "");
            out.put("pc", "");
            return out;
        }
        Map<String, Object> row = rows.get(0);
        out.put("projectNo", text(row.get("ProjectNo")));
        out.put("projectName", text(row.get("ProjectName")));
        out.put("phase", text(row.get("Phase")));
        out.put("pm", text(row.get("Pm2")));
        out.put("pdm", firstNonEmpty(text(row.get("Pdm2")), text(row.get("Pdm"))));
        out.put("mc", text(row.get("Mc")));
        out.put("pc", text(row.get("Pc")));
        return out;
    }

    private Map<String, String[]> loadProjectListLookupCached() {
        long now = System.currentTimeMillis();
        Map<String, String[]> cached = cachedProjectListLookup;
        if (cached != null && now - cachedProjectListLookupAt < PROJECT_LOOKUP_CACHE_MS) {
            return cached;
        }
        Map<String, String[]> fresh = loadProjectListLookup();
        cachedProjectListLookup = fresh;
        cachedProjectListLookupAt = now;
        return fresh;
    }

    private Map<String, String[]> loadProjectListLookup() {
        return PvaProjectListLookupUtil.buildLookup(jdbcTemplate);
    }

    private static String[] lookupProjectList(Map<String, String[]> lookup, String no, String name) {
        return lookupProjectList(lookup, no, name, false);
    }

    private static String[] lookupProjectList(Map<String, String[]> lookup, String no, String name,
                                              boolean preferName) {
        return PvaProjectListLookupUtil.lookup(lookup, no, name, preferName);
    }

    private static Identity parseRowKey(String rowKey) {
        if (rowKey == null || rowKey.trim().isEmpty()) {
            throw new IllegalArgumentException("rowKey 不能为空");
        }
        String[] parts = rowKey.split(String.valueOf(KEY_SEP), -1);
        if (parts.length < 5) {
            throw new IllegalArgumentException("rowKey 无效");
        }
        return new Identity(parts[0], parts[1], parts[2], parts[3], parts[4]);
    }

    private static void appendIdentityWhere(StringBuilder sql, List<Object> args, Identity id) {
        sql.append(" AND LTRIM(RTRIM(ISNULL(Plant, N''))) = ?");
        args.add(id.plant);
        sql.append(" AND LTRIM(RTRIM(ISNULL(MaterialNo, N''))) = ?");
        args.add(id.materialNo);
        sql.append(" AND LTRIM(RTRIM(ISNULL(StorageLocation, N''))) = ?");
        args.add(id.storageLocation);
        sql.append(" AND LTRIM(RTRIM(ISNULL(SpecialStock, N''))) = ?");
        args.add(id.specialStock);
        sql.append(" AND LTRIM(RTRIM(ISNULL(SpecialStockIndicator, N''))) = ?");
        args.add(id.specialStockIndicator);
    }

    private static String joinKey(String plant, String materialNo, String storageLocation,
                                  String specialStock, String specialStockIndicator) {
        return text(plant) + KEY_SEP + text(materialNo) + KEY_SEP + text(storageLocation) + KEY_SEP
                + text(specialStock) + KEY_SEP + text(specialStockIndicator);
    }

    private static String strategyFlag(String storageLocation) {
        return "9039".equals(text(storageLocation)) ? "是" : "否";
    }

    private String normalizeVersion(String versionNo) {
        String version = versionNo == null ? "" : versionNo.trim();
        if (version.isEmpty()) {
            version = importService.currentMonthVersion();
        }
        return version;
    }

    private static String parsedMaterialNo(Map<String, String> parsed) {
        return parsedValue(parsed, "物料号", "MaterialNo", "物料", "料号", "物料编号");
    }

    private static String parsedPlant(Map<String, String> parsed) {
        return parsedValue(parsed, "工厂", "Plant");
    }

    private static String parsedLocation(Map<String, String> parsed) {
        return parsedValue(parsed, "仓库", "StorageLocation", "库位");
    }

    private static String parsedValue(Map<String, String> parsed, String... keys) {
        if (parsed == null || keys == null) {
            return "";
        }
        for (String key : keys) {
            if (key == null || key.isEmpty()) {
                continue;
            }
            if (parsed.containsKey(key)) {
                return text(parsed.get(key));
            }
        }
        return "";
    }

    private static String firstNonBlankSharedType(Map<String, Object> row) {
        String value = text(first(row, "公用/专用", "SharedType"));
        if (!value.isEmpty() && !"NA".equalsIgnoreCase(value)) {
            return value;
        }
        return "专用";
    }

    private static Object first(Map<String, Object> row, String... keys) {
        for (String key : keys) {
            if (row.containsKey(key) && row.get(key) != null) {
                return row.get(key);
            }
        }
        return null;
    }

    private static String text(Object value) {
        if (value == null) {
            return "";
        }
        String out = String.valueOf(value).trim();
        if (out.endsWith(".0") && out.indexOf('.') == out.length() - 2) {
            return out.substring(0, out.length() - 2);
        }
        return out;
    }

    private static boolean isBlank(Object value) {
        return text(value).isEmpty();
    }

    private static Object blankToNull(String value) {
        return value == null || value.isEmpty() ? null : value;
    }

    private static String firstNonEmpty(String a, String b) {
        if (a != null && !a.isEmpty()) {
            return a;
        }
        return b == null ? "" : b;
    }

    private static final class Identity {
        private final String plant;
        private final String materialNo;
        private final String storageLocation;
        private final String specialStock;
        private final String specialStockIndicator;
        private final String projectName;
        private final String projectNo;
        private final boolean projectManual;
        private final String rowKey;

        private Identity(String plant, String materialNo, String storageLocation,
                         String specialStock, String specialStockIndicator) {
            this(plant, materialNo, storageLocation, specialStock, specialStockIndicator, "", "", false);
        }

        private Identity(String plant, String materialNo, String storageLocation,
                         String specialStock, String specialStockIndicator,
                         String projectName, String projectNo) {
            this(plant, materialNo, storageLocation, specialStock, specialStockIndicator,
                    projectName, projectNo, false);
        }

        private Identity(String plant, String materialNo, String storageLocation,
                         String specialStock, String specialStockIndicator,
                         String projectName, String projectNo, boolean projectManual) {
            this.plant = text(plant);
            this.materialNo = text(materialNo);
            this.storageLocation = text(storageLocation);
            this.specialStock = text(specialStock);
            this.specialStockIndicator = text(specialStockIndicator);
            this.projectName = text(projectName);
            this.projectNo = text(projectNo);
            this.projectManual = projectManual;
            this.rowKey = buildRowKey(this.plant, this.materialNo, this.storageLocation,
                    this.specialStock, this.specialStockIndicator);
        }

        private static Identity fromRow(Map<String, Object> row) {
            return new Identity(
                    text(row.get("Plant")),
                    text(row.get("MaterialNo")),
                    text(row.get("StorageLocation")),
                    text(row.get("SpecialStock")),
                    text(row.get("SpecialStockIndicator")),
                    text(row.get("ProjectName")),
                    text(row.get("ProjectNo")),
                    isTruthy(row.get("ProjectManual")));
        }

        private static boolean isTruthy(Object value) {
            if (value == null) {
                return false;
            }
            if (value instanceof Boolean) {
                return ((Boolean) value).booleanValue();
            }
            if (value instanceof Number) {
                return ((Number) value).intValue() != 0;
            }
            String text = String.valueOf(value).trim();
            return "1".equals(text) || "true".equalsIgnoreCase(text) || "Y".equalsIgnoreCase(text);
        }
    }
}
