package com.poi.mtrpart;

import com.poi.common.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletResponse;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/mtr-mirror")
public class MtrMirrorQueryController {

    private final MtrMirrorQueryService queryService;

    public MtrMirrorQueryController(MtrMirrorQueryService queryService) {
        this.queryService = queryService;
    }

    @PostMapping("/{tableKey}/query")
    public Result<Map<String, Object>> query(@PathVariable String tableKey,
                                             @RequestBody(required = false) MtrMirrorQueryRequest request) {
        try {
            return Result.success(queryService.query(tableKey, request));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("料号副本查询失败 {}", tableKey, e);
            return Result.error("查询失败");
        }
    }

    @PostMapping("/{tableKey}/options")
    public Result<Map<String, Object>> options(@PathVariable String tableKey,
                                               @RequestBody(required = false) MtrMirrorQueryRequest request) {
        try {
            return Result.success(queryService.options(tableKey, request));
        } catch (IllegalArgumentException e) {
            return Result.error(e.getMessage());
        } catch (Exception e) {
            log.error("料号副本筛选项失败 {}", tableKey, e);
            return Result.error("筛选项读取失败");
        }
    }

    @PostMapping("/{tableKey}/export")
    public void export(@PathVariable String tableKey,
                       @RequestBody(required = false) MtrMirrorQueryRequest request,
                       HttpServletResponse response) {
        try {
            queryService.exportAll(tableKey, request, response);
        } catch (IllegalArgumentException e) {
            writeError(response, 400, e.getMessage());
        } catch (Exception e) {
            log.error("料号副本导出失败 {}", tableKey, e);
            writeError(response, 500, "导出失败");
        }
    }

    private static void writeError(HttpServletResponse response, int status, String message) {
        try {
            if (response.isCommitted()) {
                return;
            }
            response.reset();
            response.setStatus(status);
            response.setContentType("application/json;charset=UTF-8");
            String safe = message == null ? "操作失败" : message.replace("\\", "\\\\").replace("\"", "\\\"");
            response.getWriter().write("{\"code\":" + status + ",\"message\":\"" + safe + "\"}");
        } catch (Exception ignore) {
            /* ignore */
        }
    }
}
