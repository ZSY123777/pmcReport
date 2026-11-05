package com.poi.controller;

import com.poi.common.Result;
import com.poi.schema.SysBizAuditService;
import com.poi.service.DeployNotifyConfigService;
import com.poi.service.DeployVersionService;
import com.poi.service.FileVaultAuthService;
import com.poi.util.ApiMessageUtils;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import javax.servlet.http.HttpServletRequest;
import java.util.Map;

/**
 * Ubuntu 部署版本中控（Web → deploy-control.sh）。
 */
@Slf4j
@RestController
@RequestMapping("/deploy/version")
public class DeployVersionController {

    @Autowired
    private DeployVersionService deployVersionService;

    @Autowired
    private DeployNotifyConfigService deployNotifyConfigService;

    @Autowired
    private FileVaultAuthService fileVaultAuthService;

    @Autowired(required = false)
    private SysBizAuditService bizAuditService;

    @GetMapping("/overview")
    public Result<Map<String, Object>> overview(HttpServletRequest request) {
        try {
            requireManager(request);
            return Result.success("查询成功", deployVersionService.overview());
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "加载部署版本失败", log);
        }
    }

    @GetMapping("/status")
    public Result<Map<String, Object>> status(HttpServletRequest request) {
        try {
            requireManager(request);
            return Result.success("查询成功", deployVersionService.status());
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "加载部署状态失败", log);
        }
    }

    @PostMapping("/activate")
    public Result<Map<String, Object>> activate(@RequestBody ActivateRequest body, HttpServletRequest request) {
        try {
            String operator = requireManager(request);
            if (body == null || !StringUtils.hasText(body.getVersion())) {
                throw new IllegalArgumentException("version 不能为空");
            }
            Map<String, Object> data = deployVersionService.activate(
                    body.getVersion().trim(), body.isAgentOnly(), operator);
            if (bizAuditService != null) {
                bizAuditService.ok(SysBizAuditService.MOD_DEPLOY, "activate", operator, "version",
                        body.getVersion().trim(), "切换版本 " + body.getVersion().trim(), data);
            }
            return Result.success("版本切换已提交", data);
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "切换版本失败", log);
        }
    }

    @PostMapping("/rollback")
    public Result<Map<String, Object>> rollback(HttpServletRequest request) {
        try {
            String operator = requireManager(request);
            Map<String, Object> data = deployVersionService.rollbackLastSuccess(operator);
            if (bizAuditService != null) {
                bizAuditService.ok(SysBizAuditService.MOD_DEPLOY, "rollback", operator, "version",
                        null, "回滚到上次成功版本", data);
            }
            return Result.success("已回滚到上次成功版本", data);
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "回滚失败", log);
        }
    }

    @PostMapping("/register")
    public Result<Map<String, Object>> register(@RequestBody RegisterRequest body, HttpServletRequest request) {
        try {
            String operator = requireManager(request);
            if (body == null || !StringUtils.hasText(body.getVersion())) {
                throw new IllegalArgumentException("version 不能为空");
            }
            return Result.success("已登记版本",
                    deployVersionService.register(body.getVersion().trim(), operator, body.getNote()));
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "登记版本失败", log);
        }
    }

    @PostMapping("/mark-success")
    public Result<Map<String, Object>> markSuccess(@RequestBody VersionRequest body, HttpServletRequest request) {
        try {
            String operator = requireManager(request);
            if (body == null || !StringUtils.hasText(body.getVersion())) {
                throw new IllegalArgumentException("version 不能为空");
            }
            return Result.success("已标记为成功",
                    deployVersionService.markSuccess(body.getVersion().trim(), operator));
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "标记成功失败", log);
        }
    }

    @PostMapping("/mark-failed")
    public Result<Map<String, Object>> markFailed(@RequestBody VersionRequest body, HttpServletRequest request) {
        try {
            String operator = requireManager(request);
            if (body == null || !StringUtils.hasText(body.getVersion())) {
                throw new IllegalArgumentException("version 不能为空");
            }
            return Result.success("已标记为失败",
                    deployVersionService.markFailed(body.getVersion().trim(), operator));
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "标记失败失败", log);
        }
    }

    @PostMapping("/delete")
    public Result<Map<String, Object>> delete(@RequestBody VersionRequest body, HttpServletRequest request) {
        try {
            String operator = requireManager(request);
            if (body == null || !StringUtils.hasText(body.getVersion())) {
                throw new IllegalArgumentException("version 不能为空");
            }
            Map<String, Object> data = deployVersionService.deleteVersion(body.getVersion().trim(), operator);
            if (bizAuditService != null) {
                bizAuditService.ok(SysBizAuditService.MOD_DEPLOY, "delete", operator, "version",
                        body.getVersion().trim(), "删除版本 " + body.getVersion().trim(), data);
            }
            return Result.success("版本已删除", data);
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "删除版本失败", log);
        }
    }

    /** 部署私信：收件人配置 + 环境状态 */
    @GetMapping("/notify-config")
    public Result<Map<String, Object>> notifyConfig(HttpServletRequest request) {
        try {
            requireManager(request);
            return Result.success("查询成功", deployNotifyConfigService.getConfigView());
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "加载部署私信配置失败", log);
        }
    }

    @PutMapping("/notify-config")
    public Result<Map<String, Object>> saveNotifyConfig(@RequestBody DeployNotifyConfigService.NotifyConfig body,
                                                        HttpServletRequest request) {
        try {
            String operator = requireManager(request);
            Map<String, Object> data = deployNotifyConfigService.saveConfig(body);
            if (bizAuditService != null) {
                bizAuditService.ok(SysBizAuditService.MOD_DEPLOY, "notify-config", operator, "config",
                        null, "更新部署私信收件人", data);
            }
            return Result.success("已保存部署私信配置", data);
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "保存部署私信配置失败", log);
        }
    }

    /** 切换/回滚完成后由前端调用；仅 Ubuntu 正式环境真正发私信 */
    @PostMapping("/notify-deployed")
    public Result<Map<String, Object>> notifyDeployed(@RequestBody NotifyDeployedRequest body,
                                                      HttpServletRequest request) {
        try {
            String operator = requireManager(request);
            String action = body == null || !StringUtils.hasText(body.getAction())
                    ? "switch" : body.getAction().trim();
            String version = body == null ? null : body.getVersion();
            String from = body == null ? null : body.getFromVersion();
            String fromBuiltAt = body == null ? null : body.getFromBuiltAt();
            Boolean gitFilesUploaded = body == null ? null : body.getGitFilesUploaded();
            Map<String, Object> data = deployNotifyConfigService.notifyDeployedAsync(
                    action, version, from, fromBuiltAt, gitFilesUploaded, operator);
            return Result.success("部署私信已处理", data);
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "部署私信失败", log);
        }
    }

    @PostMapping("/notify-test")
    public Result<Map<String, Object>> notifyTest(HttpServletRequest request) {
        try {
            String operator = requireManager(request);
            return Result.success("测试私信已发送", deployNotifyConfigService.sendTest(operator));
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "测试私信失败", log);
        }
    }

    private String requireManager(HttpServletRequest request) {
        String token = FileVaultAuthController.resolveToken(request);
        Map<String, Object> me = fileVaultAuthService.currentUser(token);
        Object mgr = me == null ? null : me.get("isManager");
        if (!(mgr instanceof Boolean) || !((Boolean) mgr)) {
            throw new IllegalArgumentException("无权访问，仅超级管理员可操作");
        }
        Object name = me.get("username");
        return name == null ? "" : String.valueOf(name);
    }

    @Data
    public static class ActivateRequest {
        private String version;
        private boolean agentOnly;
    }

    @Data
    public static class RegisterRequest {
        private String version;
        private String note;
    }

    @Data
    public static class VersionRequest {
        private String version;
    }

    @Data
    public static class NotifyDeployedRequest {
        /** switch / rollback */
        private String action;
        private String version;
        private String fromVersion;
        /** 上个版本构建/更新时间（builtAt） */
        private String fromBuiltAt;
        /** 本次文件是否已全部上传 git（写入私信提醒） */
        private Boolean gitFilesUploaded;
    }
}
