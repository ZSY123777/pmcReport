package com.pva.controller;

import com.pva.arrivalplanbitable.ArrivalPlanBitableMatrixService;
import com.pva.arrivalplanbitable.ArrivalPlanBitableSyncService;
import com.pva.common.Result;
import com.pva.arrivalplanbitable.ArrivalPlanBitableStore;
import com.pva.config.ArrivalPlanBitableProperties;
import com.pva.config.PvaAuthInterceptor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 飞书多维表格到料计划：全量入库 + 按「月内四周」矩阵展示（与 TOP7 飞书 Sheet 互不干扰）。
 */
@RestController
@RequestMapping("/arrival-plan-bitable")
public class ArrivalPlanBitableController {

    private final ArrivalPlanBitableMatrixService matrixService;
    private final ArrivalPlanBitableSyncService syncService;
    private final ArrivalPlanBitableStore store;
    private final ArrivalPlanBitableProperties properties;

    public ArrivalPlanBitableController(
            ArrivalPlanBitableMatrixService matrixService,
            ArrivalPlanBitableSyncService syncService,
            ArrivalPlanBitableStore store,
            ArrivalPlanBitableProperties properties) {
        this.matrixService = matrixService;
        this.syncService = syncService;
        this.store = store;
        this.properties = properties;
    }

    @GetMapping("/matrix")
    public Result<Map<String, Object>> matrix() {
        return Result.success(matrixService.buildMatrix());
    }

    @GetMapping("/export-xlsx")
    public ResponseEntity<byte[]> exportXlsx() throws Exception {
        byte[] data = matrixService.exportXlsx();
        String fileName = matrixService.exportXlsxFileName();
        String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replace("+", "%20");
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"arrival-plan-matrix.xlsx\"; filename*=UTF-8''" + encoded)
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .body(data);
    }

    /** 手工全量提取（与 8:00 / 12:00 定时相同逻辑，写入人记当前登录用户）。 */
    @PostMapping("/sync")
    public Result<Map<String, Object>> sync(HttpServletRequest request) {
        String who = resolveUser(request);
        return Result.success("提取完成", syncService.syncNow("manual", who));
    }

    @PostMapping("/pull")
    public Result<Map<String, Object>> pull(HttpServletRequest request) {
        return sync(request);
    }

    @GetMapping("/status")
    public Result<Map<String, Object>> status() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("enabled", properties.isEnabled());
        m.put("schedulerEnabled", properties.isSchedulerEnabled());
        m.put("feishuConfigured", properties.isFeishuConfigured());
        m.put("cronMorning", properties.getCronMorning());
        m.put("cronNoon", properties.getCronNoon());
        m.put("notifyEnabled", properties.getNotify().isEnabled());
        m.put("sourceUrl", properties.sourceUrl());
        m.put("rowCount", store.rowCount());
        m.put("lastSync", store.lastSync());
        return Result.success(m);
    }

    @GetMapping("/meta")
    public Result<Map<String, Object>> statusAlias() {
        return status();
    }

    private static String resolveUser(HttpServletRequest request) {
        if (request == null) {
            return "system";
        }
        Object user = request.getAttribute(PvaAuthInterceptor.ATTR_USERNAME);
        if (user != null && StringUtils.hasText(String.valueOf(user))) {
            return String.valueOf(user).trim();
        }
        return "system";
    }
}