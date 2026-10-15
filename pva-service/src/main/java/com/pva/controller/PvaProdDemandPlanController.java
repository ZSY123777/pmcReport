package com.pva.controller;

import com.pva.common.Result;
import com.pva.service.PvaProdDemandPlanService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.pva.service.PpProdDemandXlsmExporter;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/prod-demand-plan")
public class PvaProdDemandPlanController {

    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    private final PvaProdDemandPlanService service;

    public PvaProdDemandPlanController(PvaProdDemandPlanService service) {
        this.service = service;
    }

    @GetMapping("/meta")
    public Result<Map<String, Object>> meta(@RequestParam(value = "mc", required = false) String mc) {
        return Result.success(service.meta(mc));
    }

    @GetMapping("/sheet-tabs")
    public Result<List<Map<String, Object>>> sheetTabs(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo) {
        return Result.success(service.sheetTabs(mc, versionNo));
    }

    @GetMapping("/sheet-data")
    public Result<Map<String, Object>> sheetData(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestParam("sheetKey") String sheetKey,
            @RequestParam(value = "rowOffset", required = false) Integer rowOffset,
            @RequestParam(value = "rowLimit", required = false) Integer rowLimit) {
        return Result.success(service.sheetData(mc, versionNo, sheetKey, rowOffset, rowLimit));
    }

    @GetMapping("/preview")
    public Result<Map<String, Object>> preview(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo) {
        return Result.success(service.preview(mc, versionNo));
    }

    @PostMapping("/import")
    public Result<Map<String, Object>> importExcel(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam("file") MultipartFile file) throws Exception {
        return Result.success("导入完成", service.importExcel(mc, file));
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> exportExcel(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestParam(value = "projectType", required = false) String projectType,
            @RequestParam(value = "scope", required = false, defaultValue = "full") String scope) throws Exception {
        byte[] bytes = service.exportExcel(mc, versionNo, projectType, scope);
        boolean pc = "pc".equalsIgnoreCase(scope) || "mine".equalsIgnoreCase(scope);
        String suffix = pc ? "_我的投产明细" : ((projectType == null || projectType.isEmpty()) ? "" : "_" + projectType);
        String ext = pc && PpProdDemandXlsmExporter.isMacroEnabledWorkbook(bytes) ? ".xlsm" : ".xlsx";
        String name = "投产需求计划" + suffix + "_" + LocalDateTime.now().format(STAMP) + ext;
        String filename = URLEncoder.encode(name, StandardCharsets.UTF_8.name()).replace("+", "%20");
        MediaType media = ext.equals(".xlsm")
                ? MediaType.parseMediaType("application/vnd.ms-excel.sheet.macroEnabled.12")
                : MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + filename)
                .contentType(media)
                .body(bytes);
    }

    @PostMapping("/submit-json")
    public Result<Map<String, Object>> submitJson(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestBody Map<String, Object> body) {
        return Result.success("提交完成", service.submitJson(mc, versionNo, body));
    }

    @PostMapping("/submit-import")
    public Result<Map<String, Object>> submitImport(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestParam("file") MultipartFile file) throws Exception {
        return Result.success("提交完成", service.submitImportExcel(mc, versionNo, file));
    }

    @PostMapping("/submit-grid")
    public Result<Map<String, Object>> submitGrid(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestBody Map<String, Object> body) {
        return Result.success("提交完成", service.submitGrid(mc, body));
    }

    @GetMapping("/diff")
    public Result<Map<String, Object>> diff(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestParam(value = "compareVersionNo", required = false) String compareVersionNo) {
        return Result.success(service.diff(mc, versionNo, compareVersionNo));
    }
}
