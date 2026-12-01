package com.pva.controller;

import com.pva.PvaUploadAccess;
import com.pva.common.Result;
import com.pva.dto.ImportResult;
import com.pva.excel.PvaTableRegistry;
import com.pva.excel.TableSpec;
import com.pva.service.PvaImportService;
import com.pva.service.PvaInventoryEditExportFilter;
import com.pva.service.RdConsumeMaterialCostSync;
import com.pva.service.RdConsumeOriginalStore;
import com.pva.service.PvaInventoryEditService;
import com.pva.service.PvaOpoEditService;
import com.pva.service.PvaPortalService;
import com.pva.service.PvaProjectListService;
import com.pva.service.PvaReportService;
import com.pva.service.PvaViewAllService;
import com.pva.config.PvaAuthInterceptor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletRequest;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping
public class PvaImportController {

    private final PvaImportService importService;
    private final PvaReportService reportService;
    private final PvaProjectListService projectListService;
    private final PvaInventoryEditService inventoryEditService;
    private final PvaOpoEditService opoEditService;
    private final PvaViewAllService viewAllService;
    private final PvaPortalService portalService;
    private final RdConsumeOriginalStore rdConsumeOriginalStore;

    public PvaImportController(PvaImportService importService, PvaReportService reportService,
                               PvaProjectListService projectListService,
                               PvaInventoryEditService inventoryEditService,
                               PvaOpoEditService opoEditService,
                               PvaViewAllService viewAllService,
                               PvaPortalService portalService,
                               RdConsumeOriginalStore rdConsumeOriginalStore) {
        this.importService = importService;
        this.reportService = reportService;
        this.projectListService = projectListService;
        this.inventoryEditService = inventoryEditService;
        this.opoEditService = opoEditService;
        this.viewAllService = viewAllService;
        this.portalService = portalService;
        this.rdConsumeOriginalStore = rdConsumeOriginalStore;
    }

    @GetMapping("/health")
    public Result<String> health() {
        return Result.success("pva-service ok");
    }

    @GetMapping("/tables")
    public Result<List<Map<String, String>>> tables() {
        List<Map<String, String>> list = new ArrayList<Map<String, String>>();
        for (TableSpec spec : PvaTableRegistry.all().values()) {
            Map<String, String> item = new LinkedHashMap<String, String>();
            item.put("key", spec.getKey());
            item.put("tableName", spec.getTableName());
            item.put("label", spec.getLabel());
            list.add(item);
        }
        return Result.success(list);
    }

    @GetMapping("/stats")
    public Result<List<Map<String, Object>>> stats() {
        return Result.success(importService.versionStats());
    }

    /** 物耗页直接看价值分析里全部研发物料消耗上传，不另做一份、不按月隔开。 */
    @GetMapping("/rd-consume/uploads")
    public Result<List<Map<String, Object>>> rdConsumeUploads() {
        try {
            List<Map<String, Object>> uploads = importService.listRdConsumeUploads();
            for (Map<String, Object> row : uploads) {
                Object version = row.get("versionNo");
                String ver = version == null ? "" : String.valueOf(version).trim();
                row.put("fileName", rdConsumeOriginalStore.fileName(ver));
            }
            return Result.success(uploads);
        } catch (Exception e) {
            return Result.error("读取研发物料消耗上传记录失败：" + e.getMessage());
        }
    }

    @GetMapping("/rd-consume/rows")
    public Result<Map<String, Object>> rdConsumeRows(@RequestParam("versionNo") String versionNo) {
        return Result.success(importService.rdConsumeRows(versionNo));
    }

    @GetMapping("/db-tables")
    public Result<List<String>> dbTables() {
        return Result.success(importService.listRelatedTables());
    }

    @GetMapping("/current-version")
    public Result<Map<String, String>> currentVersion() {
        Map<String, String> item = new LinkedHashMap<String, String>();
        item.put("versionNo", importService.currentMonthVersion());
        return Result.success(item);
    }

    @PostMapping("/import/{tableKey}")
    public Result<ImportResult> importOne(
            @PathVariable String tableKey,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "mc", required = false) String mc
    ) {
        PvaUploadAccess.require(mc);
        return Result.success("导入成功", importService.importExcel(tableKey, file));
    }

    @GetMapping("/template/{tableKey}")
    public ResponseEntity<byte[]> template(
            @PathVariable String tableKey,
            @RequestParam(value = "mc", required = false) String mc
    ) throws Exception {
        PvaUploadAccess.require(mc);
        TableSpec spec = PvaTableRegistry.require(tableKey);
        return xlsxFile(importService.exportTemplate(tableKey),
                spec.getTableName() + "_template.xlsx",
                spec.getLabel() + "_模板.xlsx");
    }

    @GetMapping("/export/{tableKey}")
    public ResponseEntity<byte[]> exportTable(
            @PathVariable String tableKey,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestParam(value = "mc", required = false) String mc
    ) throws Exception {
        PvaUploadAccess.require(mc);
        TableSpec spec = PvaTableRegistry.require(tableKey);
        String ver = versionNo == null ? "" : versionNo.trim();
        String suffix = spec.isUseVersionNo() && !ver.isEmpty() ? "_" + ver : "";
        return xlsxFile(importService.exportTable(tableKey, ver.isEmpty() ? null : ver),
                spec.getTableName() + suffix + ".xlsx",
                spec.getLabel() + suffix + ".xlsx");
    }

    /** 物耗页版本下拉：只返回月份，不扫各表行数。 */
    @GetMapping("/analysis-summary-versions")
    public Result<List<String>> analysisSummaryVersions() {
        return Result.success(importService.analysisSnapshotVersions());
    }

    /**
     * 物耗定时任务：有哪些月份可以做分析汇总。只接受本机且带内部令牌的调用。
     */
    @GetMapping("/internal/analysis-summary-versions")
    public Result<List<String>> analysisSummaryVersionsForMaterialCost() {
        return Result.success(importService.analysisSnapshotVersions());
    }

    /**
     * 物耗定时任务：取该月全量分析汇总-PDM（不按登录人过滤）。只接受本机且带内部令牌的调用。
     */
    @GetMapping("/internal/analysis-summary")
    public Result<PvaReportService.ReportData> analysisSummaryForMaterialCost(
            @RequestParam("versionNo") String versionNo
    ) {
        String ver = versionNo == null ? "" : versionNo.trim();
        if (!ver.matches("\\d{6}")) {
            throw new IllegalArgumentException("版本号须为 YYYYMM");
        }
        return Result.success(reportService.queryForSystemSync("analysisSummary", ver));
    }

    /**
     * 月度物耗来取研发物料消耗原文件。只接受本机且带内部令牌的调用。
     */
    @GetMapping("/internal/rd-consume-file")
    public ResponseEntity<byte[]> rdConsumeFileForMaterialCost(
            @RequestParam(value = "versionNo", required = false) String versionNo
    ) throws Exception {
        String ver = (versionNo == null || versionNo.trim().isEmpty())
                ? importService.currentMonthVersion()
                : versionNo.trim();
        RdConsumeOriginalStore.Saved saved = rdConsumeOriginalStore.load(ver);
        if (saved != null) {
            String lower = saved.fileName.toLowerCase();
            if (lower.endsWith(".xls") && !lower.endsWith(".xlsx") && !lower.endsWith(".xlsm")) {
                return officeFile(saved.bytes, "rdConsume_" + ver + ".xls", saved.fileName,
                        "application/vnd.ms-excel");
            }
            return xlsxFile(saved.bytes, "rdConsume_" + ver + ".xlsx", saved.fileName);
        }
        byte[] exported = importService.exportRdConsumeForMaterialCost(ver);
        return xlsxFile(exported, "rdConsume_" + ver + ".xlsx", "研发物料消耗_" + ver + ".xlsx");
    }

    private static ResponseEntity<byte[]> xlsxFile(byte[] bytes, String asciiName, String displayName) {
        return officeFile(bytes, asciiName, displayName,
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
    }

    private static ResponseEntity<byte[]> xlsmFile(byte[] bytes, String asciiName, String displayName) {
        return officeFile(bytes, asciiName, displayName,
                "application/vnd.ms-excel.sheet.macroEnabled.12");
    }

    private static String[] inventoryOfficeNames(String versionNo, boolean macro) {
        String version = versionNo == null ? "" : versionNo.trim();
        String stamp = com.pva.util.PvaDateTimes.nowExportStamp();
        String ext = macro ? ".xlsm" : ".xlsx";
        return new String[]{
                "SAP_inventory_" + version + "_" + stamp + ext,
                "库存明细_" + stamp + ext
        };
    }

    private static String[] inventoryXlsmNames(String versionNo) {
        return inventoryOfficeNames(versionNo, true);
    }

    private static ResponseEntity<byte[]> officeFile(byte[] bytes, String asciiName, String displayName,
                                                     String contentType) {
        String encoded = URLEncoder.encode(displayName, StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(contentType))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + asciiName + "\"; filename*=UTF-8''" + encoded)
                .body(bytes);
    }

    @GetMapping("/reports")
    public Result<List<Map<String, String>>> reports() {
        return Result.success(reportService.reports());
    }

    @GetMapping("/mc-scope")
    public Result<Map<String, Object>> mcScope(
            @RequestParam(value = "mc", required = false) String mc
    ) {
        return Result.success(viewAllService.scope(mc));
    }

    @GetMapping("/portal/pages")
    public Result<List<Map<String, Object>>> portalPages() {
        return Result.success(portalService.listPages());
    }

    @GetMapping("/portal/me/visible-pages")
    public Result<Map<String, Object>> myVisiblePages(
            @RequestParam(value = "mc", required = false) String mc,
            HttpServletRequest request
    ) {
        return Result.success(portalService.myVisiblePages(mc, PvaAuthInterceptor.resolveAuthToken(request)));
    }

    @GetMapping("/view-all-users")
    public Result<List<String>> viewAllUsers() {
        return Result.success(viewAllService.list());
    }

    @PutMapping("/view-all-users")
    public Result<List<String>> saveViewAllUsers(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestBody(required = false) Map<String, Object> body
    ) {
        List<String> names = new ArrayList<String>();
        Object raw = body == null ? null : body.get("usernames");
        if (raw instanceof List) {
            for (Object item : (List<?>) raw) {
                if (item != null) {
                    names.add(String.valueOf(item));
                }
            }
        }
        return Result.success("已保存", viewAllService.save(mc, names));
    }

    @GetMapping("/project-list")
    public Result<Map<String, Object>> projectList(
            @RequestParam(value = "mc", required = false) String mc
    ) {
        return Result.success(projectListService.list(mc));
    }

    @PutMapping("/project-list")
    public Result<Map<String, Object>> updateProjectList(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestBody(required = false) Map<String, Object> body
    ) {
        Map<String, Object> fields = body == null ? new LinkedHashMap<String, Object>() : new LinkedHashMap<String, Object>(body);
        Object no = fields.remove("projectNo");
        if (no == null) {
            no = fields.remove("ProjectNo");
        }
        if (no == null) {
            no = fields.remove("项目号");
        }
        return Result.success("已更新", projectListService.update(mc, no == null ? "" : String.valueOf(no), fields));
    }

    @PutMapping("/project-list/mark-all")
    public Result<Map<String, Object>> markAllProjectList(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestBody(required = false) List<Map<String, Object>> rows
    ) {
        return Result.success("已全部标记更新", projectListService.markAll(mc, rows));
    }

    @GetMapping("/inventory-edit")
    public Result<Map<String, Object>> inventoryEditList(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo
    ) {
        return Result.success(inventoryEditService.list(mc, versionNo));
    }

    @PutMapping("/inventory-edit")
    public Result<Map<String, Object>> inventoryEditUpdate(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestBody(required = false) Map<String, Object> body
    ) {
        Map<String, Object> payload = body == null ? new LinkedHashMap<String, Object>() : body;
        Object rowKey = payload.remove("rowKey");
        if (rowKey == null) {
            rowKey = payload.remove("_rowKey");
        }
        return Result.success("已更新",
                inventoryEditService.update(mc, versionNo,
                        rowKey == null ? "" : String.valueOf(rowKey), payload));
    }

    @PostMapping("/inventory-edit/import")
    public Result<Map<String, Object>> inventoryEditImport(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestParam("file") MultipartFile file
    ) throws Exception {
        return Result.success("导入完成", inventoryEditService.importExcel(mc, versionNo, file));
    }

    @GetMapping("/inventory-edit/export")
    public ResponseEntity<byte[]> inventoryEditExport(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            HttpServletRequest request
    ) throws Exception {
        return inventoryEditExportFiltered(mc, versionNo, null, request);
    }

    @PostMapping("/inventory-edit/export")
    public ResponseEntity<byte[]> inventoryEditExportFiltered(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestBody(required = false) Map<String, Object> body,
            HttpServletRequest request
    ) throws Exception {
        String version = versionNo == null || versionNo.trim().isEmpty()
                ? importService.currentMonthVersion() : versionNo.trim();
        boolean macro = inventoryEditService.isEditableVersion(version);
        String[] names = inventoryOfficeNames(version, macro);
        List<String> rowKeys = extractRowKeys(body);
        Map<String, List<String>> columnFilters = PvaInventoryEditExportFilter.parseColumnFilters(
                body == null ? null : body.get("columnFilters"));
        String keyword = extractExportKeyword(body);
        List<Map<String, Object>> displayRows = PvaInventoryEditExportFilter.parseDisplayRows(
                body == null ? null : body.get("displayRows"));
        String fvToken = fvAuthToken(request);
        boolean subset = (displayRows != null && !displayRows.isEmpty())
                || (columnFilters != null && !columnFilters.isEmpty())
                || (keyword != null && !keyword.isEmpty())
                || (rowKeys != null && !rowKeys.isEmpty());
        byte[] bytes = subset
                ? inventoryEditService.exportExcel(mc, version, rowKeys, columnFilters, keyword, displayRows, fvToken)
                : inventoryEditService.exportExcel(mc, version, null, fvToken);
        return macro ? xlsmFile(bytes, names[0], names[1]) : xlsxFile(bytes, names[0], names[1]);
    }

    @PutMapping("/inventory-edit/mark-all")
    public Result<Map<String, Object>> inventoryEditMarkAll(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestBody(required = false) List<Map<String, Object>> rows
    ) {
        return Result.success("已全部标记提交", inventoryEditService.markAllSubmitted(mc, versionNo, rows));
    }

    @PutMapping("/inventory-edit/submit-modified")
    public Result<Map<String, Object>> inventoryEditSubmitModified(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestBody List<Map<String, Object>> rows
    ) {
        return Result.success("已提交修改", inventoryEditService.submitModifiedRows(mc, versionNo, rows));
    }

    @PostMapping("/inventory-edit/mark-all")
    public Result<Map<String, Object>> inventoryEditMarkAllPost(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestBody(required = false) List<Map<String, Object>> rows
    ) {
        return Result.success("已全部标记提交", inventoryEditService.markAllSubmitted(mc, versionNo, rows));
    }

    @GetMapping("/inventory-export")
    public ResponseEntity<byte[]> inventoryExport(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            HttpServletRequest request
    ) throws Exception {
        String version = versionNo == null || versionNo.trim().isEmpty()
                ? importService.currentMonthVersion() : versionNo.trim();
        boolean macro = inventoryEditService.isEditableVersion(version);
        String[] names = inventoryOfficeNames(version, macro);
        byte[] bytes = inventoryEditService.exportExcel(mc, version, null, fvAuthToken(request));
        return macro ? xlsmFile(bytes, names[0], names[1]) : xlsxFile(bytes, names[0], names[1]);
    }

    @PostMapping("/inventory-export/import")
    public Result<Map<String, Object>> inventoryExportImport(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestParam("file") MultipartFile file
    ) throws Exception {
        return Result.success("导入完成", inventoryEditService.importExcel(mc, versionNo, file));
    }

    @PostMapping("/inventory-export/import-json")
    public Result<Map<String, Object>> inventoryExportImportJson(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestBody List<Map<String, Object>> rows
    ) {
        return Result.success("导入完成", inventoryEditService.importExportJsonRows(mc, versionNo, rows));
    }

    @PostMapping("/inventory-export/import-project-list-json")
    public Result<Map<String, Object>> inventoryExportImportProjectListJson(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestBody(required = false) List<Map<String, Object>> rows
    ) {
        return Result.success("项目清单已同步", inventoryEditService.importProjectListJsonRows(mc, rows));
    }

    @PostMapping("/inventory-edit/import-project-list-json")
    public Result<Map<String, Object>> inventoryEditImportProjectListJson(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestBody(required = false) List<Map<String, Object>> rows
    ) {
        return Result.success("项目清单已同步", inventoryEditService.importProjectListJsonRows(mc, rows));
    }

    @PutMapping("/inventory-export/mark-all")
    public Result<Map<String, Object>> inventoryExportMarkAll(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestBody(required = false) List<Map<String, Object>> rows
    ) {
        return Result.success("已全部标记提交", inventoryEditService.markAllSubmitted(mc, versionNo, rows));
    }

    @PostMapping("/inventory-export/mark-all")
    public Result<Map<String, Object>> inventoryExportMarkAllPost(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestBody(required = false) List<Map<String, Object>> rows
    ) {
        return Result.success("已全部标记提交", inventoryEditService.markAllSubmitted(mc, versionNo, rows));
    }

    @GetMapping("/opo-edit")
    public Result<Map<String, Object>> opoEditList(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo
    ) {
        return Result.success(opoEditService.list(mc, versionNo));
    }

    @PutMapping("/opo-edit")
    public Result<Map<String, Object>> opoEditUpdate(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestBody(required = false) Map<String, Object> body
    ) {
        Map<String, Object> payload = body == null ? new LinkedHashMap<String, Object>() : body;
        Object rowKey = payload.remove("rowKey");
        if (rowKey == null) {
            rowKey = payload.remove("_rowKey");
        }
        return Result.success("已更新",
                opoEditService.update(mc, versionNo, rowKey == null ? "" : String.valueOf(rowKey), payload));
    }

    @PostMapping("/opo-edit/import")
    public Result<Map<String, Object>> opoEditImport(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestParam("file") MultipartFile file
    ) throws Exception {
        return Result.success("导入完成", opoEditService.importExcel(mc, versionNo, file));
    }

    @GetMapping("/opo-edit/export")
    public ResponseEntity<byte[]> opoEditExport(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            HttpServletRequest request
    ) throws Exception {
        return opoEditExportFiltered(mc, versionNo, null, request);
    }

    @PostMapping("/opo-edit/export")
    public ResponseEntity<byte[]> opoEditExportFiltered(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestBody(required = false) Map<String, Object> body,
            HttpServletRequest request
    ) throws Exception {
        String version = versionNo == null || versionNo.trim().isEmpty()
                ? importService.currentMonthVersion() : versionNo.trim();
        boolean macro = opoEditService.isEditableVersion(version);
        String[] names = opoOfficeNames(version, macro);
        List<String> rowKeys = extractRowKeys(body);
        String fvToken = fvAuthToken(request);
        byte[] bytes = rowKeys == null || rowKeys.isEmpty()
                ? opoEditService.exportExcel(mc, version, null, fvToken)
                : opoEditService.exportExcel(mc, version, rowKeys, fvToken);
        return macro ? xlsmFile(bytes, names[0], names[1]) : xlsxFile(bytes, names[0], names[1]);
    }

    @PutMapping("/opo-edit/mark-all")
    public Result<Map<String, Object>> opoEditMarkAll(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestBody(required = false) List<Map<String, Object>> rows
    ) {
        return Result.success("已全部标记提交", opoEditService.markAllSubmitted(mc, versionNo, rows));
    }

    @PutMapping("/opo-edit/submit-modified")
    public Result<Map<String, Object>> opoEditSubmitModified(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestBody List<Map<String, Object>> rows
    ) {
        return Result.success("已提交修改", opoEditService.submitModifiedRows(mc, versionNo, rows));
    }

    @PostMapping("/opo-export/import-json")
    public Result<Map<String, Object>> opoExportImportJson(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestBody List<Map<String, Object>> rows
    ) {
        return Result.success("导入完成", opoEditService.importExportJsonRows(mc, versionNo, rows));
    }

    /** Excel 宏「全部提交」在 batched import-json 后 PUT 空 body（与 inventory-export 一致） */
    @PutMapping("/opo-export/mark-all")
    public Result<Map<String, Object>> opoExportMarkAllPut(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestBody(required = false) List<Map<String, Object>> rows
    ) {
        return Result.success("已全部标记提交", opoEditService.markAllSubmitted(mc, versionNo, rows));
    }

    @PostMapping("/opo-export/mark-all")
    public Result<Map<String, Object>> opoExportMarkAllPost(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestBody(required = false) List<Map<String, Object>> rows
    ) {
        return Result.success("已全部标记提交", opoEditService.markAllSubmitted(mc, versionNo, rows));
    }

    private static String[] opoOfficeNames(String versionNo, boolean macro) {
        String version = versionNo == null ? "" : versionNo.trim();
        String stamp = com.pva.util.PvaDateTimes.nowExportStamp();
        String ext = macro ? ".xlsm" : ".xlsx";
        return new String[]{
                "OPO_" + version + "_" + stamp + ext,
                "OPO" + stamp + ext
        };
    }

    @GetMapping("/reports/{reportKey}")
    public Result<PvaReportService.ReportData> report(
            @PathVariable String reportKey,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestParam(value = "limit", defaultValue = "20000") int limit,
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "refresh", defaultValue = "false") boolean refresh
    ) {
        if (refresh) {
            // 清分析汇总内存缓存 + 项目清单索引；日常查询仍走缓存
            reportService.clearFactsCache();
        }
        return Result.success(reportService.query(
                reportKey,
                versionNo == null || versionNo.trim().isEmpty()
                        ? importService.currentMonthVersion() : versionNo.trim(),
                limit,
                mc));
    }

    /** 仅清缓存，不查数。改完项目清单/预算后可用，再点查询即可。 */
    @PostMapping("/reports/clear-cache")
    public Result<Map<String, Object>> clearReportCache() {
        reportService.clearFactsCache();
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("cleared", Boolean.TRUE);
        return Result.success(body);
    }

    @GetMapping("/reports/{reportKey}/export")
    public ResponseEntity<byte[]> exportReport(
            @PathVariable String reportKey,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestParam(value = "limit", defaultValue = "20000") int limit,
            @RequestParam(value = "mc", required = false) String mc
    ) throws Exception {
        byte[] bytes = reportService.export(
                reportKey,
                versionNo == null || versionNo.trim().isEmpty()
                        ? importService.currentMonthVersion() : versionNo.trim(),
                limit,
                mc);
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"pva-" + reportKey + ".xlsx\"")
                .body(bytes);
    }

    @GetMapping("/reports/export-all")
    public ResponseEntity<byte[]> exportAllReports(
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestParam(value = "mc", required = false) String mc
    ) throws Exception {
        String version = versionNo == null || versionNo.trim().isEmpty()
                ? importService.currentMonthVersion() : versionNo.trim();
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"pva-report-all.xlsx\"")
                .body(reportService.exportAll(version, mc));
    }

    private static String fvAuthToken(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        return PvaAuthInterceptor.resolveAuthToken(request);
    }

    @SuppressWarnings("unchecked")
    private static List<String> extractRowKeys(Map<String, Object> body) {
        if (body == null || body.isEmpty()) {
            return null;
        }
        Object raw = body.get("rowKeys");
        if (raw == null) {
            raw = body.get("rowkeys");
        }
        if (!(raw instanceof List)) {
            return null;
        }
        List<String> out = new ArrayList<String>();
        for (Object item : (List<Object>) raw) {
            if (item == null) {
                continue;
            }
            String key = String.valueOf(item).trim();
            if (!key.isEmpty()) {
                out.add(key);
            }
        }
        return out.isEmpty() ? null : out;
    }

    private static String extractExportKeyword(Map<String, Object> body) {
        if (body == null) {
            return "";
        }
        Object raw = body.get("keyword");
        if (raw == null) {
            return "";
        }
        return String.valueOf(raw).trim();
    }
}
