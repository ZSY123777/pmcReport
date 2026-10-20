package com.poi.controller;

import com.poi.common.Result;
import com.poi.feishu.FeishuPushOutboxService;
import com.poi.schema.LogQuerySupport;
import com.poi.schema.LogWaterMarkService;
import com.poi.schema.SysBizAuditService;
import com.poi.schema.SysRuntimeHealthService;
import com.poi.service.FileVaultAuthService;
import com.poi.util.ApiMessageUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 系统记录中心：业务审计 / 异常 / SQL 补丁 / 飞书推送。
 * 列表查询限 3 秒、有界 COUNT、不拉 NVARCHAR(MAX) 大字段。
 */
@Slf4j
@RestController
@RequestMapping("/sys-records")
public class SysRecordsController {

    @Autowired
    private SysBizAuditService bizAuditService;

    @Autowired
    private FeishuPushOutboxService outboxService;

    @Autowired
    private FileVaultAuthService fileVaultAuthService;

    @Autowired
    private DataSource dataSource;

    @Autowired
    private LogWaterMarkService waterMarkService;

    @Autowired
    private SysRuntimeHealthService runtimeHealthService;

    @Autowired
    private com.poi.schema.SysRuntimeMetricService runtimeMetricService;

    /** Win / Ubuntu / JVM / DB 实时态势（失败项 ok=false，不抛） */
    @GetMapping("/runtime-health")
    public Result<Map<String, Object>> runtimeHealth(HttpServletRequest request) {
        try {
            requireManager(request);
            return Result.success("查询成功", runtimeHealthService.snapshot());
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "加载运行态势失败", log);
        }
    }

    /**
     * 单组件指标序列：折线（近 N 小时）+ 按日 min/max/avg。
     * component=jvm|win|ubu|db，metric 默认 jvm→heapPct，其它→latencyMs
     */
    @GetMapping("/runtime-metrics")
    public Result<Map<String, Object>> runtimeMetrics(
            @RequestParam(value = "component", defaultValue = "jvm") String component,
            @RequestParam(value = "metric", required = false) String metric,
            @RequestParam(value = "hours", defaultValue = "24") int hours,
            @RequestParam(value = "days", defaultValue = "7") int days,
            HttpServletRequest request) {
        try {
            requireManager(request);
            return Result.success("查询成功",
                    runtimeMetricService.query(component, metric, hours, days));
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "加载运行指标失败", log);
        }
    }

    @GetMapping("/watermark")
    public Result<Map<String, Object>> watermarkStatus(HttpServletRequest request) {
        try {
            requireManager(request);
            return Result.success("查询成功", waterMarkService.status());
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "加载日志水位失败", log);
        }
    }

    /** 手动触发一轮水位归档：超期日志迁入 *_archive */
    @PostMapping("/watermark/archive")
    public Result<Map<String, Object>> watermarkArchive(HttpServletRequest request) {
        try {
            requireManager(request);
            return Result.success("水位归档完成", waterMarkService.archiveAll());
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "水位归档失败", log);
        }
    }

    /** @deprecated 兼容旧路径，行为同 archive */
    @PostMapping("/watermark/trim")
    public Result<Map<String, Object>> watermarkTrim(HttpServletRequest request) {
        return watermarkArchive(request);
    }

    @GetMapping("/biz-audit")
    public Result<Map<String, Object>> bizAudit(
            @RequestParam(value = "moduleKey", required = false) String moduleKey,
            @RequestParam(value = "actionKey", required = false) String actionKey,
            @RequestParam(value = "actor", required = false) String actor,
            @RequestParam(value = "success", required = false) Boolean success,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "size", defaultValue = "20") int size,
            HttpServletRequest request) {
        try {
            requireManager(request);
            return Result.success("查询成功",
                    bizAuditService.list(moduleKey, actionKey, actor, success, page, size));
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "加载业务审计失败", log);
        }
    }

    @GetMapping("/biz-audit/{id}")
    public Result<Map<String, Object>> bizAuditDetail(@PathVariable("id") long id,
                                                      HttpServletRequest request) {
        try {
            requireManager(request);
            Map<String, Object> row = bizAuditService.getDetail(id);
            if (row == null) {
                throw new IllegalArgumentException("记录不存在");
            }
            return Result.success("查询成功", row);
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "加载业务审计详情失败", log);
        }
    }

    @GetMapping("/exceptions")
    public Result<Map<String, Object>> exceptions(
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "size", defaultValue = "20") int size,
            HttpServletRequest request) {
        try {
            requireManager(request);
            // 列表不带 stack_trace
            return Result.success("查询成功", pageTableFast(
                    "sys_exception_log",
                    "id, source, path, exception_class, message, username, created_at",
                    page, size));
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "加载异常记录失败", log);
        }
    }

    @GetMapping("/exceptions/{id}")
    public Result<Map<String, Object>> exceptionDetail(@PathVariable("id") long id,
                                                       HttpServletRequest request) {
        try {
            requireManager(request);
            List<Map<String, Object>> rows = LogQuerySupport.queryMaps(dataSource,
                    "SELECT TOP 1 id, source, path, exception_class, message, stack_trace, username, created_at "
                            + "FROM dbo.sys_exception_log WHERE id = ?", id);
            if (rows.isEmpty()) {
                throw new IllegalArgumentException("记录不存在");
            }
            return Result.success("查询成功", camelRow(rows.get(0)));
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "加载异常详情失败", log);
        }
    }

    @GetMapping("/schema-patches")
    public Result<Map<String, Object>> schemaPatches(
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "size", defaultValue = "20") int size,
            HttpServletRequest request) {
        try {
            requireManager(request);
            return Result.success("查询成功", pageTableFast(
                    "schema_patch_log",
                    "id, patch_id, file_name, status, message, applied_at",
                    page, size));
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "加载补丁记录失败", log);
        }
    }

    @GetMapping("/feishu-outbox")
    public Result<Map<String, Object>> feishuOutbox(
            @RequestParam(value = "channel", required = false) String channel,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "formNo", required = false) String formNo,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "size", defaultValue = "20") int size,
            HttpServletRequest request) {
        try {
            requireManager(request);
            return Result.success("查询成功",
                    outboxService.listHistory(channel, status, formNo, null, page, size));
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "加载飞书推送记录失败", log);
        }
    }

    @GetMapping("/feishu-outbox/{id}")
    public Result<Map<String, Object>> feishuOutboxDetail(@PathVariable("id") long id,
                                                          HttpServletRequest request) {
        try {
            requireManager(request);
            Map<String, Object> row = outboxService.getHistoryDetail(id);
            if (row == null) {
                throw new IllegalArgumentException("记录不存在");
            }
            return Result.success("查询成功", row);
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "加载飞书推送详情失败", log);
        }
    }

    /**
     * 飞书图片推送预览：按单号重渲染建单物料表 PNG（outbox 不存二进制）。
     */
    @GetMapping("/feishu-outbox/{id}/preview-image")
    public ResponseEntity<byte[]> feishuOutboxPreviewImage(@PathVariable("id") long id,
                                                           HttpServletRequest request) {
        try {
            requireManager(request);
            byte[] png = outboxService.renderHistoryPreviewPng(id);
            if (png == null || png.length == 0) {
                return ResponseEntity.notFound().build();
            }
            return ResponseEntity.ok()
                    .header(HttpHeaders.CACHE_CONTROL, "private, max-age=60")
                    .contentType(MediaType.IMAGE_PNG)
                    .body(png);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        } catch (Exception e) {
            log.warn("飞书推送图片预览失败 id={}: {}", id, e.getMessage());
            return ResponseEntity.internalServerError().build();
        }
    }

    @GetMapping("/tokens")
    public Result<Map<String, Object>> tokens(
            @RequestParam(value = "username", required = false) String username,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "page", defaultValue = "1") int page,
            @RequestParam(value = "size", defaultValue = "30") int size,
            HttpServletRequest request) {
        try {
            requireManager(request);
            return Result.success("查询成功", fileVaultAuthService.pageManagedTokens(username, status, page, size));
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "加载登录 Token 失败", log);
        }
    }

    @PostMapping("/tokens/{id}/revoke")
    public Result<Void> revokeToken(@PathVariable("id") Long id, HttpServletRequest request) {
        try {
            Map<String, Object> me = requireManager(request);
            String actor = me.get("username") == null ? "" : String.valueOf(me.get("username"));
            fileVaultAuthService.revokeManagedToken(id, actor, request);
            return Result.success("已吊销", null);
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "吊销登录失败", log);
        }
    }

    @GetMapping("/overview")
    public Result<Map<String, Object>> overview(HttpServletRequest request) {
        try {
            requireManager(request);
            Map<String, Object> out = new LinkedHashMap<>();
            // 分区估算，毫秒级，不做 COUNT(*)
            out.put("bizAudit", LogQuerySupport.approxRows(dataSource, "sys_biz_audit_log"));
            out.put("exceptions", LogQuerySupport.approxRows(dataSource, "sys_exception_log"));
            out.put("schemaPatches", LogQuerySupport.approxRows(dataSource, "schema_patch_log"));
            out.put("feishuOutbox", LogQuerySupport.approxRows(dataSource, "feishu_push_outbox"));
            out.put("tokens", fileVaultAuthService.countActiveTokens());
            out.put("approx", true);
            return Result.success("查询成功", out);
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "加载记录概览失败", log);
        }
    }

    private Map<String, Object> pageTableFast(String table, String columns, int page, int size) {
        if (!LogQuerySupport.tableExists(dataSource, table)) {
            return LogQuerySupport.pageResult(1, size, 0, false, Collections.emptyList());
        }
        int pageNo = LogQuerySupport.pageNo(page);
        int pageSize = LogQuerySupport.pageSize(size);
        long offset = LogQuerySupport.offset(pageNo, pageSize);
        long total = LogQuerySupport.approxRows(dataSource, table);
        List<Map<String, Object>> rows = LogQuerySupport.pageByIdDesc(
                dataSource, table, columns, "", offset, pageSize);
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            list.add(camelRow(row));
        }
        return LogQuerySupport.pageResult(pageNo, pageSize, total, true, list);
    }

    private static Map<String, Object> camelRow(Map<String, Object> row) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (Map.Entry<String, Object> e : row.entrySet()) {
            m.put(LogQuerySupport.toCamel(e.getKey()), e.getValue());
        }
        return m;
    }

    private Map<String, Object> requireManager(HttpServletRequest request) {
        String token = FileVaultAuthController.resolveToken(request);
        Map<String, Object> me = fileVaultAuthService.currentUser(token);
        Object mgr = me == null ? null : me.get("isManager");
        if (!(mgr instanceof Boolean) || !((Boolean) mgr)) {
            throw new IllegalArgumentException("无权访问，仅超级管理员可查看系统记录");
        }
        return me;
    }
}
