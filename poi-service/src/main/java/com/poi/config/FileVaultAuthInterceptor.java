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
        String username = resolveUsername(request);
        if (StringUtils.hasText(username)) {
            request.setAttribute("fileVaultUsername", username);
            return true;
        }
        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
        response.setContentType("application/json;charset=UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(Result.error(401, "请先登录文件库")));
        return false;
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
