package com.pva.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pva.service.RdConsumeMaterialCostSync;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.Cookie;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 校验文件库登录：转发 Cookie / X-Budget-Fv-Auth 到 poi-service /file-vault/auth/me。
 */
@Slf4j
@Component
public class PvaAuthInterceptor implements HandlerInterceptor {

    public static final String AUTH_HEADER = "X-Budget-Fv-Auth";
    public static final String COOKIE_NAME = "budget_fv_auth_token";
    public static final String ATTR_USERNAME = "fileVaultUsername";

    /** 新鲜缓存：轮询接口不必每次请求都打到 poi。 */
    private static final long AUTH_FRESH_MS = 30_000L;
    /** poi 短暂超时/数据库抖动时，允许用近期缓存兜底，避免误弹登录。 */
    private static final long AUTH_STALE_MS = 5 * 60_000L;

    private final Map<String, AuthCacheEntry> authCache = new ConcurrentHashMap<String, AuthCacheEntry>();

    @Autowired
    private SecurityHardeningProperties securityProperties;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        if (isInternalMaterialCostPath(request)) {
            if (isLoopback(request) && internalTokenOk(request)) {
                return true;
            }
            writeUnauthorized(response, "仅本机内部任务可调用该接口");
            return false;
        }
        if (!securityProperties.getAuth().isEnabled()) {
            return true;
        }
        String uri = normalizeUri(request);
        if ("/health".equals(uri)) {
            return true;
        }
        // ONLYOFFICE Document Server 是独立容器，它拉文件 / 回写保存时带不上用户的
        // 浏览器 Cookie。这些接口内部用 HMAC token 校验（见 OnlyOfficeTokenService），
        // 这里直接放行——比在 WebConfig 里配 excludePathPatterns 更可靠，
        // 不受 AntPathMatcher 通配差异影响。
        if (isOnlyOfficeServerCall(uri)) {
            return true;
        }

        String token = resolveToken(request);
        if (!StringUtils.hasText(token)) {
            writeUnauthorized(response, "请先登录");
            return false;
        }
        long now = System.currentTimeMillis();
        String username = freshCached(token, now);
        if (username == null) {
            AuthCheck check = validateWithPoi(token);
            if (check.username != null) {
                username = check.username;
                authCache.put(token, new AuthCacheEntry(
                        username, now + AUTH_FRESH_MS, now + AUTH_STALE_MS));
            } else if (check.transientFailure) {
                // poi 只是暂时不可达/数据库抖动，不是登录失效：绝不能返回 401，
                // 否则前端会把正常登录态清掉，突然弹登录框。
                username = staleCached(token, now);
                if (username == null) {
                    log.warn("登录校验暂时不可用，返回 503: {}", check.reason);
                    writeServiceUnavailable(response, "登录校验暂时不可用，请稍后重试");
                    return false;
                }
                log.warn("登录校验暂时不可用，使用缓存会话放行: {}", check.reason);
            } else {
                authCache.remove(token);
                writeUnauthorized(response, "登录已失效，请重新登录");
                return false;
            }
        }
        request.setAttribute(ATTR_USERNAME, username);
        return true;
    }

    private String freshCached(String token, long now) {
        AuthCacheEntry entry = authCache.get(token);
        return entry != null && now <= entry.freshUntil ? entry.username : null;
    }

    private String staleCached(String token, long now) {
        AuthCacheEntry entry = authCache.get(token);
        return entry != null && now <= entry.staleUntil ? entry.username : null;
    }

    private AuthCheck validateWithPoi(String token) {
        String base = securityProperties.getAuth().getPoiBaseUrl();
        if (!StringUtils.hasText(base)) {
            return AuthCheck.temporary("poi-base-url 未配置");
        }
        HttpURLConnection conn = null;
        try {
            URL url = new URL(base.replaceAll("/+$", "") + "/file-vault/auth/me");
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(securityProperties.getAuth().getConnectTimeoutMs());
            conn.setReadTimeout(securityProperties.getAuth().getReadTimeoutMs());
            conn.setRequestProperty(AUTH_HEADER, token.trim());
            conn.setRequestProperty(HttpHeaders.ACCEPT, "application/json");
            int code = conn.getResponseCode();
            InputStream in = code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream();
            if (in == null) {
                if (code == 401 || code == 403) {
                    return AuthCheck.invalid();
                }
                return AuthCheck.temporary("HTTP " + code);
            }
            JsonNode root;
            try {
                root = objectMapper.readTree(in);
            } catch (Exception e) {
                return AuthCheck.temporary("响应解析失败");
            }
            int resultCode = root == null ? -1 : root.path("code").asInt(-1);
            if (code == 401 || code == 403 || resultCode == 401) {
                return AuthCheck.invalid();
            }
            if (code >= 200 && code < 300 && resultCode == 200) {
                JsonNode data = root.path("data");
                String username = text(data, "username");
                if (!StringUtils.hasText(username)) {
                    username = text(data, "name");
                }
                return StringUtils.hasText(username)
                        ? AuthCheck.success(username.trim()) : AuthCheck.invalid();
            }
            return AuthCheck.temporary("HTTP " + code + " code=" + resultCode);
        } catch (Exception e) {
            return AuthCheck.temporary(e.getClass().getSimpleName() + ": " + e.getMessage());
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static String text(JsonNode node, String field) {
        if (node == null || node.isMissingNode()) {
            return null;
        }
        JsonNode v = node.get(field);
        return v == null || v.isNull() ? null : v.asText();
    }

    /** 供导出 xlsm 写入宏配置、Controller 透传等场景使用。 */
    public static String resolveAuthToken(HttpServletRequest request) {
        return resolveToken(request);
    }

    private static String resolveToken(HttpServletRequest request) {
        String header = request.getHeader(AUTH_HEADER);
        if (StringUtils.hasText(header)) {
            return header.trim();
        }
        Cookie[] cookies = request.getCookies();
        if (cookies != null) {
            for (Cookie c : cookies) {
                if (COOKIE_NAME.equals(c.getName()) && StringUtils.hasText(c.getValue())) {
                    return c.getValue().trim();
                }
            }
        }
        String auth = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (StringUtils.hasText(auth) && auth.regionMatches(true, 0, "Bearer ", 0, 7)) {
            return auth.substring(7).trim();
        }
        return null;
    }

    private static boolean isInternalMaterialCostPath(HttpServletRequest request) {
        String uri = normalizeUri(request);
        return "/internal/rd-consume-file".equals(uri)
                || "/internal/analysis-summary".equals(uri)
                || "/internal/analysis-summary-versions".equals(uri)
                || "/internal/auto-fetch/run".equals(uri)
                || "/internal/location-owner/sync".equals(uri);
    }

    private boolean internalTokenOk(HttpServletRequest request) {
        String configured = securityProperties.getInternalToken();
        if (!StringUtils.hasText(configured)) {
            configured = "rd-consume-sync";
        }
        String provided = request.getHeader(RdConsumeMaterialCostSync.INTERNAL_HEADER);
        if (!StringUtils.hasText(provided)) {
            return false;
        }
        return constantTimeEquals(configured.trim(), provided.trim());
    }

    private static boolean constantTimeEquals(String a, String b) {
        byte[] left = a.getBytes(StandardCharsets.UTF_8);
        byte[] right = b.getBytes(StandardCharsets.UTF_8);
        if (left.length != right.length) {
            return false;
        }
        int diff = 0;
        for (int i = 0; i < left.length; i++) {
            diff |= left[i] ^ right[i];
        }
        return diff == 0;
    }

    private static boolean isLoopback(HttpServletRequest request) {
        String addr = request.getRemoteAddr();
        if (addr == null) {
            return false;
        }
        return "127.0.0.1".equals(addr)
                || "::1".equals(addr)
                || "0:0:0:0:0:0:0:1".equals(addr)
                || "https://example.net/id/garnet".equals(addr);
    }

    /**
     * 是否是 ONLYOFFICE Document Server 的机器调用（拉文件 / 保存回调）。
     *
     * <p>只放行这两个叶子接口；{@code /onlyoffice/{id}/config} 仍然要求登录态，
     * 因为那是浏览器发起的。</p>
     */
    private static boolean isOnlyOfficeServerCall(String uri) {
        if (uri == null) {
            return false;
        }
        boolean oo = uri.startsWith("/onlyoffice/") || uri.startsWith("/oo-excel/");
        if (!oo) {
            return false;
        }
        return uri.endsWith("/download") || uri.endsWith("/callback");
    }

    private static String normalizeUri(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri == null) {
            return "/";
        }
        String context = request.getContextPath();
        if (context != null && !context.isEmpty() && uri.startsWith(context)) {
            uri = uri.substring(context.length());
        }
        return uri.isEmpty() ? "/" : uri;
    }

    private void writeUnauthorized(HttpServletResponse response, String message) throws Exception {
        writeJson(response, HttpServletResponse.SC_UNAUTHORIZED, 401, message);
    }

    private void writeServiceUnavailable(HttpServletResponse response, String message) throws Exception {
        writeJson(response, HttpServletResponse.SC_SERVICE_UNAVAILABLE, 503, message);
    }

    private void writeJson(HttpServletResponse response, int status, int code, String message)
            throws Exception {
        response.setStatus(status);
        response.setContentType("application/json;charset=UTF-8");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", code);
        body.put("message", message);
        body.put("data", null);
        byte[] bytes = objectMapper.writeValueAsString(body).getBytes(StandardCharsets.UTF_8);
        OutputStream out = response.getOutputStream();
        out.write(bytes);
        out.flush();
    }

    private static final class AuthCacheEntry {
        final String username;
        final long freshUntil;
        final long staleUntil;

        AuthCacheEntry(String username, long freshUntil, long staleUntil) {
            this.username = username;
            this.freshUntil = freshUntil;
            this.staleUntil = staleUntil;
        }
    }

    private static final class AuthCheck {
        final String username;
        final boolean transientFailure;
        final String reason;

        private AuthCheck(String username, boolean transientFailure, String reason) {
            this.username = username;
            this.transientFailure = transientFailure;
            this.reason = reason;
        }

        static AuthCheck success(String username) {
            return new AuthCheck(username, false, "");
        }

        static AuthCheck invalid() {
            return new AuthCheck(null, false, "");
        }

        static AuthCheck temporary(String reason) {
            return new AuthCheck(null, true, reason == null ? "" : reason);
        }
    }
}
