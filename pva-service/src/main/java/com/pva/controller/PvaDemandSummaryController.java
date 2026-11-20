package com.pva.controller;

import com.pva.common.Result;
import com.pva.service.PvaDemandSummaryService;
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
import java.util.Map;

@RestController
@RequestMapping("/demand-summary")
public class PvaDemandSummaryController {

    private final PvaDemandSummaryService service;

    public PvaDemandSummaryController(PvaDemandSummaryService service) {
        this.service = service;
    }

    @GetMapping("/stats")
    public Result<Map<String, Object>> stats() {
        return Result.success(service.stats());
    }

    @PostMapping("/import")
    public Result<Map<String, Object>> importExcel(
            @RequestParam(value = "mc", required = false) String mc,
            @RequestParam("file") MultipartFile file) throws Exception {
        return Result.success("导入完成", service.importExcel(mc, file));
    }

    @GetMapping("/template")
    public ResponseEntity<byte[]> importTemplate() throws Exception {
        byte[] bytes = service.importTemplate();
        String filename = URLEncoder.encode("RD需求汇总_上传模板.xlsx", StandardCharsets.UTF_8.name())
                .replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + filename)
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(bytes);
    }

    @GetMapping("/export")
    public ResponseEntity<byte[]> exportExcel() throws Exception {
        byte[] bytes = service.exportExcel();
        String filename = URLEncoder.encode("RD需求汇总导出.xlsx", StandardCharsets.UTF_8.name())
                .replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + filename)
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(bytes);
    }
}
