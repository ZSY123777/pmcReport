package com.poi.controller;

import com.poi.common.Result;
import com.poi.schedule.ScheduledTaskAdminService;
import com.poi.service.FileVaultAuthService;
import com.poi.util.ApiMessageUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import java.util.Map;

/**
 * 定时任务管理（超管）：列表 / 修改 / 暂停 / 运行。
 */
@Slf4j
@RestController
@RequestMapping("/scheduled-tasks")
public class ScheduledTaskController {

    @Autowired
    private ScheduledTaskAdminService adminService;

    @Autowired
    private FileVaultAuthService fileVaultAuthService;

    @GetMapping
    public Result<Map<String, Object>> list(HttpServletRequest request) {
        try {
            requireManager(request);
            return Result.success("查询成功", adminService.list());
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "加载定时任务失败", log);
        }
    }

    @PutMapping("/{taskId}")
    public Result<Map<String, Object>> update(
            @PathVariable("taskId") String taskId,
            @RequestBody Map<String, Object> body,
            HttpServletRequest request) {
        try {
            Map<String, Object> me = requireManager(request);
            String op = me == null ? null : String.valueOf(me.get("username"));
            return Result.success("已保存", adminService.update(decodeId(taskId), body, op));
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "保存定时任务失败", log);
        }
    }

    @PostMapping("/{taskId}/pause")
    public Result<Map<String, Object>> pause(
            @PathVariable("taskId") String taskId,
            HttpServletRequest request) {
        try {
            Map<String, Object> me = requireManager(request);
            String op = me == null ? null : String.valueOf(me.get("username"));
            return Result.success("已暂停", adminService.setEnabled(decodeId(taskId), false, op));
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "暂停失败", log);
        }
    }

    @PostMapping("/{taskId}/resume")
    public Result<Map<String, Object>> resume(
            @PathVariable("taskId") String taskId,
            HttpServletRequest request) {
        try {
            Map<String, Object> me = requireManager(request);
            String op = me == null ? null : String.valueOf(me.get("username"));
            return Result.success("已恢复运行", adminService.setEnabled(decodeId(taskId), true, op));
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "恢复失败", log);
        }
    }

    /** 立刻异步执行一次（不改变暂停/运行状态）。 */
    @PostMapping("/{taskId}/run-now")
    public Result<Map<String, Object>> runNow(
            @PathVariable("taskId") String taskId,
            HttpServletRequest request) {
        try {
            Map<String, Object> me = requireManager(request);
            String op = me == null ? null : String.valueOf(me.get("username"));
            return Result.success("已触发立刻执行", adminService.runNow(decodeId(taskId), op));
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "立刻执行失败", log);
        }
    }

    /** 运行日志列表（可按 taskId 过滤）。 */
    @GetMapping("/runs")
    public Result<Map<String, Object>> listRuns(
            @RequestParam(value = "taskId", required = false) String taskId,
            @RequestParam(value = "page", required = false) Integer page,
            @RequestParam(value = "pageSize", required = false) Integer pageSize,
            HttpServletRequest request) {
        try {
            requireManager(request);
            return Result.success("查询成功", adminService.listRuns(taskId, page, pageSize));
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "加载运行日志失败", log);
        }
    }

    /** 单次运行详情。 */
    @GetMapping("/runs/{runId}")
    public Result<Map<String, Object>> getRun(
            @PathVariable("runId") long runId,
            HttpServletRequest request) {
        try {
            requireManager(request);
            return Result.success("查询成功", adminService.getRun(runId));
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "加载运行详情失败", log);
        }
    }

    private static String decodeId(String taskId) {
        if (!StringUtils.hasText(taskId)) {
            throw new IllegalArgumentException("taskId 不能为空");
        }
        try {
            return java.net.URLDecoder.decode(taskId, "UTF-8");
        } catch (Exception e) {
            return taskId;
        }
    }

    private Map<String, Object> requireManager(HttpServletRequest request) {
        String token = FileVaultAuthController.resolveToken(request);
        Map<String, Object> me = fileVaultAuthService.currentUser(token);
        Object mgr = me == null ? null : me.get("isManager");
        if (!(mgr instanceof Boolean) || !((Boolean) mgr)) {
            throw new IllegalArgumentException("无权访问，仅超级管理员可管理定时任务");
        }
        return me;
    }
}
