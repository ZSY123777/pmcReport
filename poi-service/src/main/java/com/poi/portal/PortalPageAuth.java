package com.poi.portal;

import com.poi.controller.FileVaultAuthController;
import com.poi.service.FileVaultAuthService;
import com.poi.service.PortalAccessService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import javax.servlet.http.HttpServletRequest;
import java.util.Map;

/**
 * 门户页鉴权：超级管理员 或 拥有对应 pageKey 即可（与侧栏授权对齐）。
 */
@Component
public class PortalPageAuth {

    @Autowired
    private FileVaultAuthService fileVaultAuthService;

    @Autowired
    private PortalAccessService portalAccessService;

    public String requirePage(HttpServletRequest request, String pageKey) {
        String token = FileVaultAuthController.resolveToken(request);
        Map<String, Object> me = fileVaultAuthService.currentUser(token);
        if (me == null) {
            throw new IllegalArgumentException("请先登录");
        }
        Object nameObj = me.get("username");
        String username = nameObj == null ? "" : String.valueOf(nameObj).trim();
        if (!StringUtils.hasText(username)) {
            throw new IllegalArgumentException("请先登录");
        }
        if (!portalAccessService.userHasPageKey(username, pageKey)) {
            throw new IllegalArgumentException("无权访问该页面");
        }
        return username;
    }

    public Map<String, Object> requirePageUser(HttpServletRequest request, String pageKey) {
        String token = FileVaultAuthController.resolveToken(request);
        Map<String, Object> me = fileVaultAuthService.currentUser(token);
        if (me == null) {
            throw new IllegalArgumentException("请先登录");
        }
        Object nameObj = me.get("username");
        String username = nameObj == null ? "" : String.valueOf(nameObj).trim();
        if (!StringUtils.hasText(username)) {
            throw new IllegalArgumentException("请先登录");
        }
        if (!portalAccessService.userHasPageKey(username, pageKey)) {
            throw new IllegalArgumentException("无权访问该页面");
        }
        return me;
    }
}
