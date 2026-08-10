package com.poi.controller;

import com.poi.arriveplanfill.ArrivePlanFillService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * 到料计划：从「瓶颈+订单看板」按替代组展开到料计划到新 sheet。
 */
@Slf4j
@RestController
@RequestMapping("/arrivePlanFill")
public class ArrivePlanFillController {

    @Autowired
    private ArrivePlanFillService arrivePlanFillService;

    @PostMapping("/process-download")
    public ResponseEntity<?> processAndDownload(@RequestParam("file") MultipartFile file) {
        try {
            return arrivePlanFillService.processAndDownload(file);
        } catch (IllegalArgumentException e) {
            log.warn("到料计划展开参数错误: {}", e.getMessage());
            return errorJson(400, e.getMessage());
        } catch (Exception e) {
            log.error("到料计划展开失败", e);
            return errorJson(500, e.getMessage() == null ? "处理失败" : e.getMessage());
        }
    }

    private static ResponseEntity<Map<String, Object>> errorJson(int status, String message) {
        Map<String, Object> body = new HashMap<>();
        body.put("code", status);
        body.put("message", message);
        return ResponseEntity.status(status)
                .contentType(new MediaType("application", "json", StandardCharsets.UTF_8))
                .body(body);
    }
}
