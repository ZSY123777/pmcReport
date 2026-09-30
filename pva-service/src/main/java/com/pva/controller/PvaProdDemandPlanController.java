package com.pva.controller;

import com.pva.common.Result;
import com.pva.service.PvaProdDemandPlanService;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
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
            @RequestParam(value = "projectType", required = false) String projectType) throws Exception {
        byte[] bytes = service.exportExcel(mc, versionNo, projectType);
        String suffix = (projectType == null || projectType.isEmpty()) ? "" : "_" + projectType;
        String name = "投产需求计划" + suffix + "_" + LocalDateTime.now().format(STAMP) + ".xlsx";
        String filename = URLEncoder.encode(name, StandardCharsets.UTF_8.name()).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + filename)
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(bytes);
    }

    @GetMapping("/diff")
    public Result<Map<String, Object>> diff(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam(value = "versionNo", required = false) String versionNo,
            @RequestParam(value = "compareVersionNo", required = false) String compareVersionNo) {
        return Result.success(service.diff(mc, versionNo, compareVersionNo));
    }
}
