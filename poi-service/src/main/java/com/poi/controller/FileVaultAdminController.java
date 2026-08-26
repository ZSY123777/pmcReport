package com.poi.controller;



import com.poi.common.Result;

import com.poi.service.FileVaultAuthService;

import com.poi.util.ApiMessageUtils;

import lombok.extern.slf4j.Slf4j;

import org.springframework.beans.factory.annotation.Autowired;

import org.springframework.web.bind.annotation.*;



import javax.servlet.http.HttpServletRequest;

import java.util.List;

import java.util.Map;



@Slf4j

@RestController

@RequestMapping("/file-vault/auth/admin")

public class FileVaultAdminController {



    @Autowired

    private FileVaultAuthService fileVaultAuthService;



    @GetMapping("/users")

    public Result<List<Map<String, Object>>> listUsers(HttpServletRequest request) {

        try {

            String token = FileVaultAuthController.resolveToken(request);

            return Result.success("查询成功", fileVaultAuthService.listUsers(token));

        } catch (Exception e) {

            return ApiMessageUtils.failResult(e, "文件库用户列表失败", log);

        }

    }



    @PostMapping("/users")

    public Result<Map<String, Object>> createUser(@RequestBody Map<String, String> body, HttpServletRequest request) {

        try {

            String token = FileVaultAuthController.resolveToken(request);

            String username = body == null ? null : body.get("username");

            String password = body == null ? null : body.get("password");

            String remark = body == null ? null : body.get("remark");

            return Result.success("已创建", fileVaultAuthService.adminCreateUser(token, username, password, remark, request));

        } catch (Exception e) {

            return ApiMessageUtils.failResult(e, "文件库创建用户失败", log);

        }

    }



    @PostMapping("/users/{id}/enabled")

    public Result<Void> setEnabled(@PathVariable Long id,

                                   @RequestBody Map<String, Object> body,

                                   HttpServletRequest request) {

        try {

            String token = FileVaultAuthController.resolveToken(request);

            boolean enabled = body != null && Boolean.TRUE.equals(body.get("enabled"));

            fileVaultAuthService.adminSetEnabled(token, id, enabled, request);

            return Result.success(enabled ? "已启用" : "已禁用", null);

        } catch (Exception e) {

            return ApiMessageUtils.failResult(e, "文件库更新用户状态失败", log);

        }

    }



    @PostMapping("/users/{id}/reset-password")

    public Result<Void> resetPassword(@PathVariable Long id,

                                      @RequestBody Map<String, String> body,

                                      HttpServletRequest request) {

        try {

            String token = FileVaultAuthController.resolveToken(request);

            String newPassword = body == null ? null : body.get("newPassword");

            fileVaultAuthService.adminResetPassword(token, id, newPassword, request);

            return Result.success("密码已重置", null);

        } catch (Exception e) {

            return ApiMessageUtils.failResult(e, "文件库重置密码失败", log);

        }

    }



    @PostMapping("/users/{id}")

    public Result<Map<String, Object>> updateUser(@PathVariable Long id,

                                                  @RequestBody Map<String, String> body,

                                                  HttpServletRequest request) {

        try {

            String token = FileVaultAuthController.resolveToken(request);

            String username = body == null ? null : body.get("username");

            String password = body == null ? null : body.get("password");

            String remark = body == null ? null : body.get("remark");

            return Result.success("已更新",

                    fileVaultAuthService.adminUpdateUser(token, id, username, password, remark, request));

        } catch (Exception e) {

            return ApiMessageUtils.failResult(e, "文件库更新用户失败", log);

        }

    }

}


