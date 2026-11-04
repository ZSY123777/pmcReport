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

    private String currentUsername(HttpServletRequest request) {
        String token = FileVaultAuthController.resolveToken(request);
        String username = fileVaultAuthService.validateToken(token, request);
        if (username == null || username.trim().isEmpty()) {
            throw new IllegalArgumentException("请先登录");
        }
        return username.trim();
    }
}
