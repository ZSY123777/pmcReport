package com.pva.config;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pva.service.RdConsumeMaterialCostSync;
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

/**
 * 校验文件库登录：转发 Cookie / X-Budget-Fv-Auth 到 poi-service /file-vault/auth/me。
 */
@Component
public class PvaAuthInterceptor implements HandlerInterceptor {

    public static final String AUTH_HEADER = "X-Budget-Fv-Auth";
    public static final String COOKIE_NAME = "budget_fv_auth_token";
    public static final String ATTR_USERNAME = "fileVaultUsername";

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
        String username = validateWithPoi(token);
        if (!StringUtils.hasText(username)) {
            writeUnauthorized(response, "登录已失效，请重新登录");
            return false;
        }
        request.setAttribute(ATTR_USERNAME, username);
        return true;
    }

    private String validateWithPoi(String token) {
        String base = securityProperties.getAuth().getPoiBaseUrl();
        if (!StringUtils.hasText(base)) {
            return null;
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
                return null;
            }
            JsonNode root = objectMapper.readTree(in);
            if (root == null || root.path("code").asInt(-1) != 200) {
                return null;
            }
            JsonNode data = root.path("data");
            String username = text(data, "username");
            if (!StringUtils.hasText(username)) {
                username = text(data, "name");
            }
            return StringUtils.hasText(username) ? username.trim() : null;
        } catch (Exception e) {
            return null;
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
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json;charset=UTF-8");
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", 401);
        body.put("message", message);
        body.put("data", null);
        byte[] bytes = objectMapper.writeValueAsString(body).getBytes(StandardCharsets.UTF_8);
        OutputStream out = response.getOutputStream();
        out.write(bytes);
        out.flush();
    }
}
