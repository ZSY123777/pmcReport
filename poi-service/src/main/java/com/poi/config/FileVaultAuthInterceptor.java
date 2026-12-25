package com.poi.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.poi.auth.FileVaultAuthCookies;
import com.poi.common.Result;
import com.poi.controller.FileVaultAuthController;
import com.poi.service.FileVaultAuthService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

@Component
public class FileVaultAuthInterceptor implements HandlerInterceptor {

    public static final String AGENT_API_KEY_HEADER = "X-Agent-Api-Key";

    @Autowired
    private FileVaultAuthService fileVaultAuthService;

    @Autowired
    private SecurityHardeningProperties securityProperties;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        if (isPublicAuthPath(request)) {
            return true;
        }
        if (isAgentPath(request) && apiKeyOk(request)) {
            request.setAttribute("fileVaultUsername", "agent-api-key");
            return true;
        }
        // 本机 RD 共享目录监视程序：无浏览器会话；本机回环或 Agent API Key 可写日志/上传
        if (isRdDemandWatchMachinePath(request) && (isLoopback(request) || apiKeyOk(request))) {
            request.setAttribute("fileVaultUsername", "rd-demand-watch");
            return true;
        }
        if (isMaterialCostPvaSync(request)) {
            if (isLoopback(request) && internalTokenOk(request)) {
                request.setAttribute("fileVaultUsername", "pva-rd-consume");
                return true;
            }
            response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write(objectMapper.writeValueAsString(
                    Result.error(401, "仅本机价值分析可同步物耗")));
            return false;
        }
        if (isMacroConfigQuery(request) && isLoopback(request)) {
            request.setAttribute("fileVaultUsername", "macro-config");
            return true;
        }
        // 宏执行时核对版本号、拉取最新源码。Excel 没有登录会话。
        if (isMacroInjectVersionQuery(request) || isMacroInjectSourceQuery(request)) {
            request.setAttribute("fileVaultUsername", "macro-inject-version");
            return true;
        }
        // 机种维护宏上传：Excel 没有登录会话。只放行查询参数 kind=sapmodel 的上传。
        // 页面上传 kind 在表单里，仍走登录。
        if (isSapModelMacroImport(request)) {
            request.setAttribute("fileVaultUsername", "");
            return true;
        }
        // 本机 Excel「提交手改」「同步项目信息」：只放行回环，且必须带 X-Mps-User。
        // 页面经本机代理打到同一地址，没有这个头，仍走登录会话，避免被当成宏用户。
        if (isMacroHandUpload(request) && isLoopback(request) && hasMacroUser(request)) {
            request.setAttribute("fileVaultUsername", macroHandUser(request));
            return true;
        }
        String username = resolveUsername(request);
        if (StringUtils.hasText(username)) {
            request.setAttribute("fileVaultUsername", username);
            if (fileVaultAuthService.mustChangePassword(username) && !isPasswordChangeAllowedPath(request)) {
                response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write(objectMapper.writeValueAsString(
                        Result.error(403, "首次登录须先修改密码")));
                return false;
            }
            if (shouldSignalAlign(request) && fileVaultAuthService.isAuthAlignDirty(username)) {
                response.setHeader(FileVaultAuthCookies.ALIGN_HEADER, "1");
            }
            return true;
        }
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(Result.error(401, "请先登录")));
        return false;
    }

    private boolean apiKeyOk(HttpServletRequest request) {
        String configured = securityProperties.getAgent().getApiKey();
        if (!StringUtils.hasText(configured)) {
            return false;
        }
        String provided = request.getHeader(AGENT_API_KEY_HEADER);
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
        return MessageDigest.isEqual(left, right);
    }

    private static boolean isMaterialCostPvaSync(HttpServletRequest request) {
        return "/materialCost/sync-from-pva".equals(normalizeUri(request));
    }

    private boolean internalTokenOk(HttpServletRequest request) {
        String configured = securityProperties.getInternalToken();
        if (!StringUtils.hasText(configured)) {
            configured = "rd-consume-sync";
        }
        String provided = request.getHeader("X-Pva-Internal");
        if (!StringUtils.hasText(provided)) {
            return false;
        }
        return constantTimeEquals(configured.trim(), provided.trim());
    }

    private static boolean isAgentPath(HttpServletRequest request) {
        String uri = normalizeUri(request);
        return uri.startsWith("/agent/");
    }

    /** 监视程序调用的写入口；查询页仍需登录。 */
    private static boolean isRdDemandWatchMachinePath(HttpServletRequest request) {
        String uri = normalizeUri(request);
        return "/rdDemandShare/watchLog".equals(uri)
                || "/rdDemandShare/watchManifest".equals(uri)
                || "/rdDemandShare/import".equals(uri)
                || "/rdDemandShare/importParsed".equals(uri)
                || "/rdDemandShare/retryProdCopy".equals(uri);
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

    /** 本机宏上传手改，以及同一人的定版。只放行 POST，且调用方必须是本机。 */
    private static boolean isMacroHandUpload(HttpServletRequest request) {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            return false;
        }
        String uri = normalizeUri(request);
        return "/model-prod-sales/upload-rollup-source".equals(uri)
                || "/model-prod-sales/confirm".equals(uri)
                || "/model-prod-sales/my-suites/import-from-macro".equals(uri);
    }

    /** 页面定版不带这个头；只有宏选定「RD/智禾 PC」后才带。 */
    private static boolean hasMacroUser(HttpServletRequest request) {
        String user = request.getHeader("X-Mps-User");
        return user != null && !user.trim().isEmpty();
    }

    /** 宏请求头里选定的上传人。 */
    private static String macroHandUser(HttpServletRequest request) {
        String user = request.getHeader("X-Mps-User");
        if (user == null) {
            return "excel-macro";
        }
        user = com.poi.modelprodsales.ModelProdSalesMacroUserCodec.fromHeader(user);
        if (user.length() > 64) {
            user = user.substring(0, 64).trim();
        }
        return StringUtils.hasText(user) ? user : "excel-macro";
    }

    /** 工作簿宏向本机要产销配置。只放行 GET，且调用方必须是本机。 */
    private static boolean isMacroConfigQuery(HttpServletRequest request) {
        if (!"GET".equalsIgnoreCase(request.getMethod())) {
            return false;
        }
        String uri = normalizeUri(request);
        return "/model-prod-sales/macro-config".equals(uri)
                || "/model-prod-sales/macro-source".equals(uri)
                || "/model-prod-sales/macro-version".equals(uri)
                || "/model-prod-sales/macro-manifest".equals(uri)
                || "/model-prod-sales/macro-parts".equals(uri)
                || "/model-prod-sales/macro-patcher".equals(uri);
    }

    private static boolean isMacroInjectVersionQuery(HttpServletRequest request) {
        return "GET".equalsIgnoreCase(request.getMethod())
                && "/macro-inject/version".equals(normalizeUri(request));
    }

    private static boolean isMacroInjectSourceQuery(HttpServletRequest request) {
        return "GET".equalsIgnoreCase(request.getMethod())
                && "/macro-inject/source".equals(normalizeUri(request));
    }

    private static boolean isSapModelMacroImport(HttpServletRequest request) {
        if (!"POST".equalsIgnoreCase(request.getMethod())) {
            return false;
        }
        if (!"/deliveryRate/import".equals(normalizeUri(request))) {
            return false;
        }
        String kind = queryParam(request, "kind");
        return kind != null && "sapmodel".equalsIgnoreCase(kind.trim());
    }

    private static String queryParam(HttpServletRequest request, String name) {
        String qs = request.getQueryString();
        if (qs == null || qs.isEmpty() || name == null) {
            return null;
        }
        String[] parts = qs.split("&");
        for (int i = 0; i < parts.length; i++) {
            String part = parts[i];
            int eq = part.indexOf('=');
            String key = eq < 0 ? part : part.substring(0, eq);
            if (!name.equals(key)) {
                continue;
            }
            if (eq < 0) {
                return "";
            }
            try {
                return java.net.URLDecoder.decode(part.substring(eq + 1), "UTF-8");
            } catch (Exception e) {
                return part.substring(eq + 1);
            }
        }
        return null;
    }

    private static boolean isPublicAuthPath(HttpServletRequest request) {
        String uri = normalizeUri(request);
        return "/file-vault/auth/login".equals(uri)
                || "/file-vault/auth/register".equals(uri)
                || "/file-vault/auth/usernames".equals(uri)
                || "/file-vault/auth/feishu/status".equals(uri)
                || "/file-vault/auth/feishu/authorize".equals(uri)
                || "/file-vault/auth/feishu/callback".equals(uri)
                || "/file-vault/auth/feishu/consume".equals(uri);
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

    private static boolean isPasswordChangeAllowedPath(HttpServletRequest request) {
        String uri = normalizeUri(request);
        return "/file-vault/auth/me".equals(uri)
                || "/file-vault/auth/logout".equals(uri)
                || "/file-vault/auth/align".equals(uri)
                || "/file-vault/auth/change-password".equals(uri)
                || "/file-vault/auth/change-profile".equals(uri);
    }

    private static boolean shouldSignalAlign(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri == null) {
            return false;
        }
        return !uri.endsWith("/file-vault/auth/align")
                && !uri.endsWith("/file-vault/auth/logout")
                && !uri.endsWith("/file-vault/auth/change-password");
    }

    private String resolveUsername(HttpServletRequest request) {
        String primary = FileVaultAuthController.resolveToken(request);
        String user = fileVaultAuthService.validateToken(primary, request);
        if (StringUtils.hasText(user)) {
            return user;
        }
        String header = request.getHeader(FileVaultAuthCookies.AUTH_HEADER);
        if (StringUtils.hasText(header)) {
            String h = header.trim();
            if (!h.equals(primary)) {
                user = fileVaultAuthService.validateToken(h, request);
                if (StringUtils.hasText(user)) {
                    return user;
                }
            }
        }
        return null;
    }
}
