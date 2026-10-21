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

@Component
public class FileVaultAuthInterceptor implements HandlerInterceptor {

    @Autowired
    private FileVaultAuthService fileVaultAuthService;

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if ("OPTIONS".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        // 双保险：登录相关公开接口不鉴权（避免 context-path / 匹配差异导致误拦）
        if (isPublicAuthPath(request)) {
            return true;
        }
        String username = resolveUsername(request);
        if (StringUtils.hasText(username)) {
            request.setAttribute("fileVaultUsername", username);
            if (shouldSignalAlign(request) && fileVaultAuthService.isAuthAlignDirty(username)) {
                response.setHeader(FileVaultAuthCookies.ALIGN_HEADER, "1");
            }
            return true;
        }
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(Result.error(401, "请先登录文件库")));
        return false;
    }

    private static boolean isPublicAuthPath(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri == null) {
            return false;
        }
        String context = request.getContextPath();
        if (context != null && !context.isEmpty() && uri.startsWith(context)) {
            uri = uri.substring(context.length());
        }
        if (uri.isEmpty()) {
            uri = "/";
        }
        return "/file-vault/auth/login".equals(uri)
                || "/file-vault/auth/register".equals(uri)
                || "/file-vault/auth/usernames".equals(uri);
    }

    /** 对齐/注销响应本身不再打标记，避免刚对齐完又被要求对齐一次 */
    private static boolean shouldSignalAlign(HttpServletRequest request) {
        String uri = request.getRequestURI();
        if (uri == null) {
            return false;
        }
        return !uri.endsWith("/file-vault/auth/align")
                && !uri.endsWith("/file-vault/auth/logout")
                && !uri.endsWith("/file-vault/auth/change-password");
    }

    /**
     * Cookie 优先；若 Cookie 已失效而请求头仍有有效 token，则回退到头（避免 iframe/多入口误伤）。
     */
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
