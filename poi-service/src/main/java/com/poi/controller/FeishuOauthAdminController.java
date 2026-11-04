package com.poi.controller;

import com.poi.common.Result;
import com.poi.feishu.FeishuOauthAdminService;
import com.poi.service.FileVaultAuthService;
import com.poi.util.ApiMessageUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpServletRequest;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/feishu/oauth-admin")
public class FeishuOauthAdminController {

    @Autowired
    private FeishuOauthAdminService adminService;
    @Autowired
    private FileVaultAuthService fileVaultAuthService;

    @GetMapping("/overview")
    public Result<Map<String, Object>> overview(HttpServletRequest request) {
        try {
            adminService.requireManager(currentUsername(request));
            return Result.success("ok", adminService.overview());
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "加载飞书管理概览失败", log);
        }
    }

    @PostMapping("/diagnose")
    public Result<Map<String, Object>> diagnose(HttpServletRequest request) {
        try {
            adminService.requireManager(currentUsername(request));
            return Result.success("自检完成", adminService.diagnose());
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "飞书连接自检失败", log);
        }
    }

    @GetMapping("/users")
    public Result<Map<String, Object>> users(@RequestParam(value = "keyword", required = false) String keyword,
                                             @RequestParam(value = "page", defaultValue = "1") int page,
                                             @RequestParam(value = "size", defaultValue = "20") int size,
                                             HttpServletRequest request) {
        try {
            adminService.requireManager(currentUsername(request));
            return Result.success("ok", adminService.pageUsers(keyword, page, size));
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "查询飞书授权用户失败", log);
        }
    }

    /** 把飞书档案绑定到系统用户（按姓名），之后飞书登录走该用户 token/角色 */
    @PostMapping("/users/{id}/bind")
    public Result<Map<String, Object>> bind(@PathVariable("id") long id,
                                            @RequestBody Map<String, Object> body,
                                            HttpServletRequest request) {
        try {
            adminService.requireManager(currentUsername(request));
            String vaultUsername = body == null ? null : String.valueOf(body.getOrDefault("vaultUsername", "")).trim();
            return Result.success("绑定成功", adminService.bindVaultUser(id, vaultUsername));
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "绑定系统用户失败", log);
        }
    }

    @PostMapping("/users/{id}/unbind")
    public Result<Map<String, Object>> unbind(@PathVariable("id") long id, HttpServletRequest request) {
        try {
            adminService.requireManager(currentUsername(request));
            return Result.success("已解绑", adminService.unbindVaultUser(id));
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "解绑失败", log);
        }
    }

    /** 按飞书姓名批量绑定同名系统用户 */
    @PostMapping("/users/auto-bind-by-name")
    public Result<Map<String, Object>> autoBind(HttpServletRequest request) {
        try {
            adminService.requireManager(currentUsername(request));
            return Result.success("自动绑定完成", adminService.autoBindByName());
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "自动绑定失败", log);
        }
    }

    /** 已绑定档案的 open_id 写回系统用户，供推送/@人 */
    @PostMapping("/users/sync-open-ids")
    public Result<Map<String, Object>> syncOpenIds(HttpServletRequest request) {
        try {
            adminService.requireManager(currentUsername(request));
            return Result.success("open_id 已同步", adminService.syncOpenIdsToVaultUsers());
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "同步 open_id 失败", log);
        }
    }

    private String currentUsername(HttpServletRequest request) {
        String token = FileVaultAuthController.resolveToken(request);
        String username = fileVaultAuthService.validateToken(token, request);
        if (username == null || username.trim().isEmpty()) {
            throw new IllegalArgumentException("请先登录");
        }
        return username.trim();
    }
}
