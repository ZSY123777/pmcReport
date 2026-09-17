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

    @GetMapping("/stats")
    public Result<List<Map<String, Object>>> stats(
            @RequestParam(value = "mc", required = false) String mc) {
        return Result.success(service.stats(mc));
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

    @GetMapping("/export")
    public ResponseEntity<byte[]> exportExcel(
            @RequestParam(value = "mc", required = false) String mc) throws Exception {
        byte[] bytes = service.exportExcel(mc);
        String filename = URLEncoder.encode("瓶颈明细导出.xlsx", StandardCharsets.UTF_8.name())
                .replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename*=UTF-8''" + filename)
                .contentType(MediaType.parseMediaType(
                        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(bytes);
    }
}
