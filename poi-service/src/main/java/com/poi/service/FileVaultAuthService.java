package com.poi.service;

import javax.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;

public interface FileVaultAuthService {

    void bootstrapAdminIfNeeded();

    Map<String, Object> login(String username, String password, HttpServletRequest request);

    Map<String, Object> register(String username, String password, HttpServletRequest request);

    Map<String, Object> currentUser(String token);

    void logout(String token, HttpServletRequest request);

    String validateToken(String token, HttpServletRequest request);

    void changePassword(String token, String oldPassword, String newPassword, HttpServletRequest request);

    boolean isManager(String username);

    /** 目录授权选人时隐藏（manager / bootstrap 等），其仍可通过 isManager 拥有全部能力且不对外露角色 */
    boolean isHiddenFromAclPicker(String username);

    List<Map<String, Object>> listUsers(String token);

    Map<String, Object> adminCreateUser(String token, String username, String password, String remark, HttpServletRequest request);

    void adminSetEnabled(String token, Long userId, boolean enabled, HttpServletRequest request);

    void adminResetPassword(String token, Long userId, String newPassword, HttpServletRequest request);
}
