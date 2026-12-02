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
        // Excel 宏在本机读排序配置，没有浏览器登录态。只放行回环上的查询，保存仍要登录。
        if (isLoopback(request) && "GET".equalsIgnoreCase(request.getMethod())
                && "/model-prod-sales/plant-config".equals(normalizeUri(request))) {
            request.setAttribute("fileVaultUsername", "excel-macro");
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
