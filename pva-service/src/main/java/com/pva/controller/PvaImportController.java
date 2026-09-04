package com.pva.controller;

import com.pva.PvaUploadAccess;
import com.pva.common.Result;
import com.pva.dto.ImportResult;
import com.pva.excel.PvaTableRegistry;
import com.pva.excel.TableSpec;
import com.pva.service.PvaImportService;
import com.pva.service.PvaProjectListService;
import com.pva.service.PvaReportService;
import com.pva.service.PvaViewAllService;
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
    private final PvaViewAllService viewAllService;

    public PvaImportController(PvaImportService importService, PvaReportService reportService,
                               PvaProjectListService projectListService, PvaViewAllService viewAllService) {
        this.importService = importService;
        this.reportService = reportService;
        this.projectListService = projectListService;
        this.viewAllService = viewAllService;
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

    private static ResponseEntity<byte[]> xlsxFile(byte[] bytes, String asciiName, String displayName) {
        String encoded = URLEncoder.encode(displayName, StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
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
            @RequestParam(value = "mc", required = false) String mc
    ) {
        return Result.success("已全部标记更新", projectListService.markAll(mc));
    }

    @GetMapping("/reports/{reportKey}")
    public Result<PvaReportService.ReportData> report(
            @PathVariable String reportKey,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestParam(value = "limit", defaultValue = "20000") int limit,
            @RequestParam(value = "mc", required = false) String mc
    ) {
        return Result.success(reportService.query(
                reportKey,
                versionNo == null || versionNo.trim().isEmpty()
                        ? importService.currentMonthVersion() : versionNo.trim(),
                limit,
                mc));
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
}
