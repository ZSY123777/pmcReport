package com.poi.controller;

import com.poi.auth.FileVaultAuthCookies;
import com.poi.common.Result;
import com.poi.feishu.FeishuOauthLoginService;
import com.poi.service.FileVaultAuthService;
import com.poi.util.ApiMessageUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLEncoder;
import java.util.Map;

/**
 * 飞书网页授权登录入口。
 */
@Slf4j
@RestController
@RequestMapping("/file-vault/auth/feishu")
public class FeishuOauthAuthController {

    @Autowired
    private FeishuOauthLoginService feishuOauthLoginService;
    @Autowired
    private FileVaultAuthService fileVaultAuthService;

    @GetMapping("/status")
    public Result<Map<String, Object>> status() {
        return Result.success("ok", feishuOauthLoginService.status());
    }

    /** 跳转到飞书授权页；return_to 为登录成功后回到的前端地址（须与配置同域，localhost/127.0.0.1 互通） */
    @GetMapping("/authorize")
    public void authorize(@RequestParam(value = "return_to", required = false) String returnTo,
                          HttpServletRequest request,
                          HttpServletResponse response) throws IOException {
        try {
            String url = feishuOauthLoginService.beginAuthorize(returnTo, request);
            response.sendRedirect(url);
        } catch (Exception e) {
            log.warn("飞书授权跳转失败: {}", e.toString());
            response.sendRedirect(errorRedirect(e.getMessage()));
        }
    }

    /** 飞书回调：换身份 → 落档案 → 发票据 → 回前端 */
    @GetMapping("/callback")
    public void callback(@RequestParam(value = "code", required = false) String code,
                         @RequestParam(value = "state", required = false) String state,
                         @RequestParam(value = "error", required = false) String error,
                         @RequestParam(value = "error_description", required = false) String errorDescription,
                         HttpServletRequest request,
                         HttpServletResponse response) throws IOException {
        try {
            if (StringUtils.hasText(error)) {
                String detail = StringUtils.hasText(errorDescription) ? errorDescription : error;
                throw new IllegalArgumentException("飞书授权失败: " + detail);
            }
            String redirect = feishuOauthLoginService.completeLogin(code, state, request);
            response.sendRedirect(redirect);
        } catch (Exception e) {
            log.warn("飞书登录回调失败: {}", e.toString());
            recordFeishuLoginFailure(request, e.getMessage());
            response.sendRedirect(errorRedirect(e.getMessage()));
        }
    }

    /** 前端用一次性票据换本系统会话（并写 Cookie） */
    @PostMapping("/consume")
    public Result<Map<String, Object>> consume(@RequestBody Map<String, String> body,
                                               HttpServletRequest request,
                                               HttpServletResponse response) {
        try {
            String ticket = body == null ? null : body.get("ticket");
            Map<String, Object> data = feishuOauthLoginService.consumeTicket(ticket);
            attachAuthCookie(request, response, data);
            return Result.success("飞书登录成功", data);
        } catch (Exception e) {
            return ApiMessageUtils.failResult(e, "飞书登录失败", log);
        }
    }

    private void attachAuthCookie(HttpServletRequest request, HttpServletResponse response, Map<String, Object> data) {
        if (data == null || data.get("token") == null) {
            return;
        }
        boolean secure = FileVaultAuthCookies.resolveSecure(request);
        int maxAge = FileVaultAuthCookies.maxAgeSeconds(fileVaultAuthService.tokenTtlDays());
        FileVaultAuthCookies.setToken(response, String.valueOf(data.get("token")), secure, maxAge);
    }

    /** 回调里的失败发生在登录事务回滚之前，必须另起事务才能留在 file_vault_login_log。 */
    private void recordFeishuLoginFailure(HttpServletRequest request, String message) {
        try {
            fileVaultAuthService.recordLoginFailure(usernameFromFeishuError(message), request,
                    "飞书登录失败：" + (message == null ? "" : message));
        } catch (Exception logEx) {
            log.warn("写入飞书登录失败日志未成功: {}", logEx.toString());
        }
    }

    private static String usernameFromFeishuError(String message) {
        if (!StringUtils.hasText(message)) {
            return null;
        }
        int start = message.indexOf('「');
        int end = message.indexOf('」', start + 1);
        if (start >= 0 && end > start) {
            return message.substring(start + 1, end).trim();
        }
        return null;
    }

    private String errorRedirect(String message) {
        String base = "/main/";
        try {
            Map<String, Object> st = feishuOauthLoginService.status();
            Object url = st.get("frontendSuccessUrl");
            if (url != null && StringUtils.hasText(String.valueOf(url))) {
                base = String.valueOf(url).trim();
            }
        } catch (Exception ignored) {
            /* keep default */
        }
        String msg = humanizeFeishuError(message);
        if (msg.length() > 180) {
            msg = msg.substring(0, 180) + "…";
        }
        String enc;
        try {
            enc = URLEncoder.encode(msg, "UTF-8");
        } catch (Exception e) {
            enc = "feishu_login_failed";
        }
        String sep = base.contains("?") ? "&" : "?";
        return base + sep + "feishu_error=" + enc;
    }

    /** 避免地址栏/登录页直接露出 SocketTimeoutException 等英文堆栈短语。 */
    static String humanizeFeishuError(String message) {
        String raw = message == null ? "" : message.trim();
        if (raw.isEmpty()) {
            return "飞书登录失败，请重试或改用账号密码登录";
        }
        String lower = raw.toLowerCase();
        if (lower.contains("sockettimeoutexception")
                || lower.contains("connect timed out")
                || lower.contains("connection timed out")
                || lower.contains("read timed out")
                || lower.contains("timeout")) {
            return "连接飞书服务器超时，请检查服务器外网或稍后重试；也可先用账号密码登录";
        }
        if (lower.contains("unknownhost") || lower.contains("failed to connect")) {
            return "无法连接飞书服务器，请检查服务器网络后重试；也可先用账号密码登录";
        }
        if (raw.startsWith("飞书")) {
            return raw;
        }
        return "飞书登录失败：" + raw;
    }
}
