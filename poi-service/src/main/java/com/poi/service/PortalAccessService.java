package com.poi.service;

import java.util.List;
import java.util.Map;

public interface PortalAccessService {

    List<Map<String, Object>> listPages();

    List<Map<String, Object>> listRoles();

    Map<String, Object> createRole(String actor, String roleKey, String roleName, String description);

    void deleteRole(String actor, Long roleId);

    List<String> getRolePageKeys(Long roleId);

    void saveRolePages(String actor, Long roleId, List<String> pageKeys);

    List<Map<String, Object>> listUserRoleBindings();

    List<Long> getUserRoleIds(String username);

    void saveUserRoles(String actor, String username, List<Long> roleIds);

    /** 当前登录用户可见 pageKey 列表；超级管理员返回全部 */
    Map<String, Object> myVisiblePages(String username);

    /**
     * 会话用的角色摘要：pageKeys + roleIds + roleNames + mode。
     * 飞书/密码登录签发 token 后附带，便于前端立刻过滤菜单。
     */
    Map<String, Object> sessionAccessSummary(String username);

    /** 用户是否拥有指定 pageKey（超级管理员恒为 true） */
    boolean userHasPageKey(String username, String pageKey);
}
