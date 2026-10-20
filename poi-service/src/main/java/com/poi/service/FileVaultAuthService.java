package com.poi.service;

import javax.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;

public interface FileVaultAuthService {

    /** 启动时清理用户表中的配置超管残留；超管账号只认配置文件 */
    void bootstrapAdminIfNeeded();

    Map<String, Object> login(String username, String password, HttpServletRequest request);

    Map<String, Object> register(String username, String password, HttpServletRequest request);

    Map<String, Object> currentUser(String token);

    void logout(String token, HttpServletRequest request);

    String validateToken(String token, HttpServletRequest request);

    void changePassword(String token, String oldPassword, String newPassword, HttpServletRequest request);

    /**
     * 个人中心自助更新：可改姓名、可改密码（至少改一项）。
     * 改密码会使当前会话失效；仅改姓名则对齐后换发 token，保持登录。
     */
    Map<String, Object> changeProfile(String token, String username, String oldPassword, String newPassword,
                                      HttpServletRequest request);

    boolean isManager(String username);

    /** 目录授权选人时隐藏（manager / bootstrap 等），其仍可通过 isManager 拥有全部能力且不对外露角色 */
    boolean isHiddenFromAclPicker(String username);

    List<Map<String, Object>> listUsers(String token);

    /** 登录/注册弹窗用：仅返回已启用用户的姓名列表（无需登录） */
    List<String> listPublicUsernames();

    Map<String, Object> adminCreateUser(String token, String username, String password, String remark, HttpServletRequest request);

    /** 管理员修改用户：可改姓名、密码、备注（密码为空则不改） */
    Map<String, Object> adminUpdateUser(String token, Long userId, String username, String password, String remark,
                                        HttpServletRequest request);

    void adminSetEnabled(String token, Long userId, boolean enabled, HttpServletRequest request);

    void adminResetPassword(String token, Long userId, String newPassword, HttpServletRequest request);

    /**
     * 未对齐时从登录时间起算；对齐成功后从最近一次对齐时间起算（天）。
     */
    int tokenTtlDays();

    /**
     * 会话对齐。reason=logout 时吊销当前用户全部登录；
     * 其余原因比较用户资料与权限，无差异则续期，有差异则换发 token，不踢下线。
     */
    Map<String, Object> alignSession(String token, String reason, HttpServletRequest request);

    /** 系统记录中心：分页查看登录 token，不返回 token 原文 */
    Map<String, Object> pageManagedTokens(String username, String status, int page, int size);

    /** 当前仍有效的登录条数 */
    long countActiveTokens();

    /** 吊销一条登录。立刻从缓存移除，该次登录下次请求即失效 */
    void revokeManagedToken(Long id, String actor, HttpServletRequest request);

    /** username 为空表示全部在线用户都要在下次请求时对齐一次 */
    void markAuthAlignDirty(String username);

    boolean isAuthAlignDirty(String username);
}
