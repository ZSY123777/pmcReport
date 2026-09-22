package com.pva.controller;

import com.pva.common.Result;
import com.pva.service.PvaBottleneckDetailService;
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
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/bottleneck-detail")
public class PvaBottleneckDetailController {

    private final PvaBottleneckDetailService service;

    public PvaBottleneckDetailController(PvaBottleneckDetailService service) {
        this.service = service;
    }

    @GetMapping("/prod-plan")
    public Result<Map<String, Object>> prodPlan(
            @RequestParam(value = "mc", required = false) String mc) {
        return Result.success(service.prodPlan(mc));
    }

    @GetMapping("/scope")
    public Result<Map<String, Object>> scope(
            @RequestParam(value = "mc", required = false) String mc) {
        return Result.success(service.scope(mc));
    }

    @PostMapping("/import")
    public Result<Map<String, Object>> importExcel(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam("file") MultipartFile file) throws Exception {
        return Result.success("导入完成", service.importExcel(mc, file));
    }

    @GetMapping("/export-warnings")
    public Result<List<String>> exportWarnings(
            @RequestParam(value = "mc", required = false) String mc) {
        return Result.success(service.exportWarnings(mc));
    }

    @GetMapping("/split-month/months")
    public Result<Map<String, Object>> splitMonthMonths(
            @RequestParam(value = "mc", required = false) String mc) {
        return Result.success(service.splitMonthMonths(mc));
    }

    @PostMapping("/split-month/apply")
    public Result<Map<String, Object>> applySplitMonth(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam("month") String month) {
        return Result.success("拆月已提交后台执行", service.applySplitMonth(mc, month));
    }

    @GetMapping("/split-month/job-status")
    public Result<Map<String, Object>> splitMonthJobStatus(
            @RequestParam(value = "mc", required = false) String mc) {
        return Result.success(service.splitMonthJobStatus(mc));
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> exportExcel(
            @RequestParam(value = "mc", required = false) String mc) throws Exception {
        long t0 = System.currentTimeMillis();
        byte[] bytes = service.exportExcel(mc);
        long elapsedMs = System.currentTimeMillis() - t0;
        String filename = URLEncoder.encode("瓶颈明细导出.xlsx", StandardCharsets.UTF_8.name())
                .replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + filename)
                .header("X-Bn-Export-Ms", String.valueOf(elapsedMs))
                .header(HttpHeaders.ACCESS_CONTROL_EXPOSE_HEADERS, "X-Bn-Export-Ms")
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(bytes);
    }
}
