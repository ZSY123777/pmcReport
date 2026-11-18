package com.poi.controller;

import com.poi.auth.FileVaultAuthCookies;
import com.poi.common.Result;
import com.poi.service.FileVaultAuthService;
import com.poi.util.ApiMessageUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/file-vault/auth")
public class FileVaultAuthController {

    @Autowired
    private FileVaultAuthService fileVaultAuthService;

    @PostMapping("/login")
    public Result<Map<String, Object>> login(@RequestBody Map<String, String> body,
                                             HttpServletRequest request,
                                             HttpServletResponse response) {
        try {
            String username = body == null ? null : body.get("username");
            String password = body == null ? null : body.get("password");
            Map<String, Object> data = fileVaultAuthService.login(username, password, request);
            attachAuthCookie(request, response, data);
            return Result.success("登录成功", data);
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "文件库登录失败", log);
        }
    }

    @PostMapping("/register")
    public Result<Map<String, Object>> register(@RequestBody Map<String, String> body,
                                                HttpServletRequest request,
                                                HttpServletResponse response) {
        try {
            String username = body == null ? null : body.get("username");
            String password = body == null ? null : body.get("password");
            Map<String, Object> data = fileVaultAuthService.register(username, password, request);
            attachAuthCookie(request, response, data);
            return Result.success("注册成功", data);
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "文件库注册失败", log);
        }
    }

    /** 登录/注册弹窗：已注册姓名列表（仅启用账号，无密码） */
    @GetMapping("/usernames")
    public Result<List<String>> listUsernames() {
        try {
            return Result.success("查询成功", fileVaultAuthService.listPublicUsernames());
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "加载用户名列表失败", log);
        }
    }

    @GetMapping("/me")
    public Result<Map<String, Object>> me(HttpServletRequest request, HttpServletResponse response) {
        try {
            String token = resolveTokenPreferringValid(request);
            Map<String, Object> data = fileVaultAuthService.currentUser(token);
            // 回写当前有效 token：旧 token 换发后这里改成新 token，页面保持登录，不走飞书授权
            String canonical = fileVaultAuthService.preferActiveToken(token);
            if (data != null && StringUtils.hasText(canonical)) {
                data.put("token", canonical.trim());
            }
            attachAuthCookie(request, response, data);
            return Result.success("查询成功", data);
        } catch (Exception e) {
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            return Result.error(401, ApiMessageUtils.toUserMessage(e));
        }
    }

    /**
     * 会话对齐：无变化则续期；有变化则换发 token 并刷新页面。不走飞书授权。
     * reason=logout 时按注销处理。
     */
    @PostMapping("/align")
    public Result<Map<String, Object>> align(@RequestBody(required = false) Map<String, String> body,
                                             HttpServletRequest request,
                                             HttpServletResponse response) {
        try {
            String reason = body == null ? null : body.get("reason");
            Map<String, Object> data = fileVaultAuthService.alignSession(
                    resolveTokenPreferringValid(request), reason, request);
            if (data != null && Boolean.TRUE.equals(data.get("loggedOut"))) {
                FileVaultAuthCookies.clearToken(response, FileVaultAuthCookies.resolveSecure(request));
                return Result.success("已退出", data);
            }
            attachAuthCookie(request, response, data);
            boolean replaced = data != null && Boolean.TRUE.equals(data.get("replaced"));
            return Result.success(replaced ? "会话已对齐" : "会话有效", data);
        } catch (Exception e) {
            if (isAuthFailure(e)) {
                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
                return Result.error(401, ApiMessageUtils.toUserMessage(e));
            }
            return ApiMessageUtils.failResult(e, "会话对齐失败", log);
        }
    }

    @PostMapping("/logout")
    public Result<Void> logout(HttpServletRequest request, HttpServletResponse response) {
        String token = resolveTokenPreferringValid(request);
        fileVaultAuthService.logout(token, request);
        FileVaultAuthCookies.clearToken(response, FileVaultAuthCookies.resolveSecure(request));
        return Result.success("已退出", null);
    }

    @PostMapping("/change-password")
    public Result<Map<String, Object>> changePassword(@RequestBody Map<String, String> body,
                                                      HttpServletRequest request,
                                                      HttpServletResponse response) {
        try {
            String token = resolveTokenPreferringValid(request);
            String oldPassword = body == null ? null : body.get("oldPassword");
            String newPassword = body == null ? null : body.get("newPassword");
            Map<String, Object> data = fileVaultAuthService.changeProfile(
                    token, null, oldPassword, newPassword, request);
            attachAuthCookie(request, response, data);
            return Result.success("密码已更新", data);
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "文件库修改密码失败", log);
        }
    }

    @PostMapping("/change-profile")
    public Result<Map<String, Object>> changeProfile(@RequestBody Map<String, String> body,
                                                     HttpServletRequest request,
                                                     HttpServletResponse response) {
        try {
            String token = resolveTokenPreferringValid(request);
            String username = body == null ? null : body.get("username");
            String oldPassword = body == null ? null : body.get("oldPassword");
            String newPassword = body == null ? null : body.get("newPassword");
            Map<String, Object> data = fileVaultAuthService.changeProfile(
                    token, username, oldPassword, newPassword, request);
            boolean pwdChanged = data != null && Boolean.TRUE.equals(data.get("passwordChanged"));
            attachAuthCookie(request, response, data);
            if (pwdChanged) {
                return Result.success("密码已更新", data);
            }
            boolean renamed = data != null && Boolean.TRUE.equals(data.get("renamed"));
            return Result.success(renamed ? "姓名已更新，登录保持有效" : "资料已更新", data);
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "文件库修改资料失败", log);
        }
    }

    private void attachAuthCookie(HttpServletRequest request, HttpServletResponse response, Map<String, Object> data) {
        if (data == null) {
            return;
        }
        Object tokenObj = data.get("token");
        if (tokenObj != null) {
            // 忽略配置里写死的 cookie-secure：必须以当前请求是否 HTTPS 为准
            boolean secure = FileVaultAuthCookies.resolveSecure(request);
            int maxAge = FileVaultAuthCookies.maxAgeSeconds(fileVaultAuthService.tokenTtlDays());
            FileVaultAuthCookies.setToken(response, String.valueOf(tokenObj), secure, maxAge);
            // token 仍留在 JSON 中：Cookie 被浏览器/反代丢弃时，前端可用 localStorage + 专用头兜底
        }
    }

    /**
     * 鉴权 token 解析：优先 HttpOnly Cookie；其次专用头 X-Budget-Fv-Auth；
     * 仍兼容旧版 query / Authorization Bearer，便于过渡。
     */
    public static String resolveToken(HttpServletRequest request) {
        if (request == null) {
            return null;
        }
        String fromCookie = FileVaultAuthCookies.readToken(request);
        if (StringUtils.hasText(fromCookie)) {
            return fromCookie.trim();
        }
        String fromHeader = request.getHeader(FileVaultAuthCookies.AUTH_HEADER);
        if (StringUtils.hasText(fromHeader)) {
            return fromHeader.trim();
        }
        // 不再接受 URL ?token=，避免进代理/访问日志
        String auth = request.getHeader("Authorization");
        if (StringUtils.hasText(auth) && auth.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return auth.substring(7).trim();
        }
        return null;
    }

    /**
     * Cookie 无效时回退到请求头 token，避免「头里有有效会话、Cookie 已过期」导致 /me 401。
     */
    private String resolveTokenPreferringValid(HttpServletRequest request) {
        String primary = resolveToken(request);
        if (StringUtils.hasText(fileVaultAuthService.validateToken(primary, request))) {
            return primary;
        }
        String header = request.getHeader(FileVaultAuthCookies.AUTH_HEADER);
        if (StringUtils.hasText(header)) {
            String h = header.trim();
            if (!h.equals(primary) && StringUtils.hasText(fileVaultAuthService.validateToken(h, request))) {
                return h;
            }
        }
        return primary;
    }

    private static boolean isAuthFailure(Exception e) {
        String msg = e == null ? "" : String.valueOf(e.getMessage());
        return msg.contains("未登录")
                || msg.contains("登录已失")
                || msg.contains("登录已过")
                || msg.contains("账号已禁用")
                || msg.contains("请重新登录");
    }
}
