package com.poi.auth;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseCookie;
import org.springframework.util.StringUtils;

import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.util.Locale;

/**
 * 文件库登录 token 走 HttpOnly Cookie，前端 JS 无法读取，降低 XSS 窃取风险。
 */
public final class FileVaultAuthCookies {

    public static final String COOKIE_NAME = "budget_fv_auth_token";
    /** 旧版 Cookie 名，登录/退出时一并清除，避免与同域其它页面混用 */
    public static final String LEGACY_COOKIE_NAME = "fv_auth_token";
    /** 前端 token 兜底专用头，避免占用通用 Authorization */
    public static final String AUTH_HEADER = "X-Budget-Fv-Auth";
    /** 权限或资料已变，前端应无感调用对齐接口换发/续期 */
    public static final String ALIGN_HEADER = "X-Budget-Fv-Align";
    /** 站点根路径，避免 Path=/poi-api 在部分反代/浏览器下 Cookie 未随页面请求保留 */
    public static final String COOKIE_PATH = "/";
    private static final int MAX_AGE_SECONDS = 30 * 24 * 60 * 60;

    private FileVaultAuthCookies() {
    }

    /** Cookie 有效期（秒），默认 30 天 */
    public static int maxAgeSeconds() {
        return MAX_AGE_SECONDS;
    }

    public static int maxAgeSeconds(int ttlDays) {
        if (ttlDays <= 0) {
            return MAX_AGE_SECONDS;
        }
        return ttlDays * 24 * 60 * 60;
    }

    /**
     * Secure 标志必须跟实际访问协议一致：
     * HTTP 下发 Secure Cookie 会被浏览器直接丢弃，表现为「登录成功但弹窗还在 / 立刻掉登录」。
     * HTTPS（含反向代理 X-Forwarded-Proto）才加 Secure。
     */
    public static boolean resolveSecure(HttpServletRequest request) {
        if (request == null) {
            return false;
        }
        if (request.isSecure()) {
            return true;
        }
        String proto = request.getHeader("X-Forwarded-Proto");
        if (StringUtils.hasText(proto)) {
            String first = proto.split(",")[0].trim().toLowerCase(Locale.ROOT);
            if (first.startsWith("https")) {
                return true;
            }
        }
        String fwdSsl = request.getHeader("X-Forwarded-Ssl");
        return StringUtils.hasText(fwdSsl) && "on".equalsIgnoreCase(fwdSsl.trim());
    }

    public static void setToken(HttpServletResponse response, String token, boolean secure) {
        setToken(response, token, secure, MAX_AGE_SECONDS);
    }

    public static void setToken(HttpServletResponse response, String token, boolean secure, int maxAgeSeconds) {
        if (response == null || token == null || token.isBlank()) {
            return;
        }
        int age = maxAgeSeconds > 0 ? maxAgeSeconds : MAX_AGE_SECONDS;
        ResponseCookie cookie = ResponseCookie.from(COOKIE_NAME, token.trim())
                .httpOnly(true)
                .secure(secure)
                .path(COOKIE_PATH)
                .sameSite("Lax")
                .maxAge(age)
                .build();
        response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        clearLegacyToken(response, secure);
    }

    public static void clearToken(HttpServletResponse response, boolean secure) {
        if (response == null) {
            return;
        }
        // 多 Path 清掉，避免历史 Cookie（Path=/ 或 /poi-api）残留导致「退出后又自动登录」
        for (String path : new String[] { COOKIE_PATH, "/poi-api" }) {
            ResponseCookie cookie = ResponseCookie.from(COOKIE_NAME, "")
                    .httpOnly(true)
                    .secure(secure)
                    .path(path)
                    .sameSite("Lax")
                    .maxAge(0)
                    .build();
            response.addHeader(HttpHeaders.SET_COOKIE, cookie.toString());
        }
        clearLegacyToken(response, secure);
    }

    /** 清除旧版 Cookie，避免与同域其它 auth 冲突 */
    public static void clearLegacyToken(HttpServletResponse response, boolean secure) {
        if (response == null) {
            return;
        }
        for (String path : new String[] { COOKIE_PATH, "/poi-api" }) {
            ResponseCookie legacy = ResponseCookie.from(LEGACY_COOKIE_NAME, "")
                    .httpOnly(true)
                    .secure(secure)
                    .path(path)
                    .sameSite("Lax")
                    .maxAge(0)
                    .build();
            response.addHeader(HttpHeaders.SET_COOKIE, legacy.toString());
        }
    }

    public static String readToken(HttpServletRequest request) {
        if (request == null || request.getCookies() == null) {
            return null;
        }
        String fromNew = readCookieValue(request, COOKIE_NAME);
        if (StringUtils.hasText(fromNew)) {
            return fromNew.trim();
        }
        String fromLegacy = readCookieValue(request, LEGACY_COOKIE_NAME);
        if (StringUtils.hasText(fromLegacy)) {
            return fromLegacy.trim();
        }
        return null;
    }

    private static String readCookieValue(HttpServletRequest request, String name) {
        for (Cookie cookie : request.getCookies()) {
            if (name.equals(cookie.getName())) {
                String v = cookie.getValue();
                if (v != null && !v.isBlank()) {
                    return v.trim();
                }
            }
        }
        return null;
    }
}
