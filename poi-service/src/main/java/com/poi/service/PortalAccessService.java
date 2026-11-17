package com.poi.service;

import java.util.List;
import java.util.Map;

public interface PortalAccessService {

    List<Map<String, Object>> listPages();

    List<Map<String, Object>> listRoles();

    Map<String, Object> createRole(String actor, String roleKey, String roleName, String description);

    void deleteRole(String actor, Long roleId);

    List<Map<String, Object>> listRoleGroups();

    Map<String, Object> createRoleGroup(String actor, String groupName, String description);

    void updateRoleGroup(String actor, Long groupId, String groupName, String description);

    void deleteRoleGroup(String actor, Long groupId);

    /** 把角色放进角色组。groupId 为空表示移出。不改变该角色的页面权限。 */
    void assignRoleGroup(String actor, Long roleId, Long groupId);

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

    /** 用户是否被分配了任一指定角色名（权限矩阵里的角色，按名称匹配） */
    boolean userHasAnyRoleName(String username, String... roleNames);
}
