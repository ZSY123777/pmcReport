package com.poi.service;

import com.poi.entity.FeishuOauthUser;
import com.poi.entity.FileVaultUser;

import javax.servlet.http.HttpServletRequest;
import java.util.List;
import java.util.Map;

public interface FileVaultAuthService {

    /** 启动时清理用户表中的配置超管残留；超管账号只认配置文件 */
    void bootstrapAdminIfNeeded();

    Map<String, Object> login(String username, String password, HttpServletRequest request);

    /**
     * 已确认身份的用户直接签发本系统会话（飞书 OAuth 等）。
     * @param auditRemark 写入登录日志的说明
     */
    Map<String, Object> issueSessionForUser(FileVaultUser user, HttpServletRequest request, String auditRemark);

    /**
     * @param rejectIfDisabled 为 false 时禁用账号也签发会话（飞书登录放行，另记日志私信）
     */
    Map<String, Object> issueSessionForUser(FileVaultUser user, HttpServletRequest request, String auditRemark,
                                            boolean rejectIfDisabled);

    /**
     * 飞书已认证、但系统里没有对应账号：签发会话，不建用户（auto-create-vault-user 关闭或无法建号时）。
     * 可见页面由门户按「无此用户」返回空。
     */
    Map<String, Object> issueSessionForUnboundIdentity(String username, HttpServletRequest request, String auditRemark);

    /**
     * 飞书首次登录且姓名未对上已有账号时，按飞书规范名自动建 file_vault_user（不写 portal_user_role，走全员默认页集合）。
     *
     * @return 新建或已存在的账号；无法建号时返回 null
     */
    FileVaultUser provisionVaultUserFromFeishu(FeishuOauthUser profile, HttpServletRequest request);

    /**
     * 飞书等外部登录在签发会话前失败。独立事务写入，避免被外层回滚一起抹掉。
     */
    void recordLoginFailure(String username, HttpServletRequest request, String message);

    Map<String, Object> register(String username, String password, HttpServletRequest request);

    Map<String, Object> currentUser(String token);

    void logout(String token, HttpServletRequest request);

    String validateToken(String token, HttpServletRequest request);

    void changePassword(String token, String oldPassword, String newPassword, HttpServletRequest request);

    Map<String, Object> changeProfile(String token, String username, String oldPassword, String newPassword,
                                      HttpServletRequest request);

    boolean isManager(String username);

    /** 目录授权选人时隐藏（manager / bootstrap 等），其仍可通过 isManager 拥有全部能力且不对外露角色 */
    boolean isHiddenFromAclPicker(String username);

    List<Map<String, Object>> listUsers(String token);

    /** 登录页已隐藏用户列表，恒返回空 */
    List<String> listPublicUsernames();

    boolean mustChangePassword(String username);

    Map<String, Object> adminCreateUser(String token, String username, String password, String remark, HttpServletRequest request);

    Map<String, Object> adminUpdateUser(String token, Long userId, String username, String password, String remark,
                                        HttpServletRequest request);

    void adminSetEnabled(String token, Long userId, boolean enabled, HttpServletRequest request);

    void adminResetPassword(String token, Long userId, String newPassword, HttpServletRequest request);

    /**
     * 未对齐时从登录时间起算；对齐成功后从最近一次对齐时间起算（天）。
     */
    int tokenTtlDays();

    /**
     * 会话对齐。reason=logout 时吊销当前用户全部登录。
     * 资料或权限有变化时换发 token 并让页面刷新；浏览器写回新 token，不走飞书授权。
     */
    Map<String, Object> alignSession(String token, String reason, HttpServletRequest request);

    /**
     * 请求里若是刚被换下的旧 token，返回当前有效 token，便于浏览器改写本地登录。
     */
    String preferActiveToken(String presentedToken);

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
