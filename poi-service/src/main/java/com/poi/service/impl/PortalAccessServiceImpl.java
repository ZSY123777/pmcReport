package com.poi.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.poi.entity.FileVaultUser;
import com.poi.entity.PortalRole;
import com.poi.entity.PortalRoleGroup;
import com.poi.entity.PortalRolePage;
import com.poi.entity.PortalUserRole;
import com.poi.mapper.FileVaultUserMapper;
import com.poi.mapper.PortalRoleGroupMapper;
import com.poi.mapper.PortalRoleMapper;
import com.poi.mapper.PortalRolePageMapper;
import com.poi.mapper.PortalUserRoleMapper;
import com.poi.menu.MenuConfigPageKeyExtractor;
import com.poi.portal.PortalPageCatalog;
import com.poi.schema.SysBizAuditService;
import com.poi.service.FileVaultAuthService;
import com.poi.entity.MenuConfig;
import com.poi.mapper.MenuConfigMapper;
import com.poi.service.PortalAccessService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Slf4j
@Service
public class PortalAccessServiceImpl implements PortalAccessService {

    @Autowired
    private PortalRoleMapper roleMapper;

    @Autowired
    private PortalRoleGroupMapper roleGroupMapper;
    @Autowired
    private PortalRolePageMapper rolePageMapper;
    @Autowired
    private PortalUserRoleMapper userRoleMapper;
    @Autowired
    private FileVaultAuthService fileVaultAuthService;
    @Autowired
    private FileVaultUserMapper fileVaultUserMapper;

    @Autowired(required = false)
    private SysBizAuditService bizAuditService;

    @Autowired(required = false)
    private MenuConfigMapper menuConfigMapper;

    private void requireManager(String actor) {
        if (!StringUtils.hasText(actor)) {
            throw new IllegalArgumentException("请先登录");
        }
        String name = actor.trim();
        // 超管或拥有「权限矩阵」pageKey 均可改角色菜单
        if (fileVaultAuthService.isManager(name) || userHasPageKey(name, "accessMatrix")) {
            return;
        }
        throw new IllegalArgumentException("无权管理页面可见性，请先在权限矩阵授权");
    }

    @Override
    public List<Map<String, Object>> listPages() {
        return PortalPageCatalog.allPages();
    }

    @Override
    public List<Map<String, Object>> listRoles() {
        ensurePortalRolesSeeded();
        List<PortalRole> roles = roleMapper.selectList(new LambdaQueryWrapper<PortalRole>().orderByAsc(PortalRole::getId));
        List<Map<String, Object>> out = new ArrayList<>();
        for (PortalRole r : roles) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", r.getId());
            m.put("roleKey", r.getRoleKey());
            m.put("roleName", r.getRoleName());
            m.put("description", r.getDescription());
            m.put("isSystem", Boolean.TRUE.equals(r.getIsSystem()));
            m.put("groupId", r.getGroupId());
            m.put("pageKeys", getRolePageKeys(r.getId()));
            out.add(m);
        }
        return out;
    }

    /** 首次保证 default 角色存在。项目价值分析页面由 pva-service 单独授权。 */
    private void ensurePortalRolesSeeded() {
        ensureDefaultRoleSeeded();
    }

    private void ensureDefaultRoleSeeded() {
        PortalRole def = findRoleByKey("default");
        if (def == null) {
            def = new PortalRole();
            def.setRoleKey("default");
            def.setRoleName("全员默认");
            def.setDescription("未单独配置时的默认可见页面集合（可改）");
            def.setIsSystem(true);
            def.setCreatedAt(LocalDateTime.now());
            roleMapper.insert(def);
        }
        Long count = rolePageMapper.selectCount(new LambdaQueryWrapper<PortalRolePage>().eq(PortalRolePage::getRoleId, def.getId()));
        if (count == null || count == 0) {
            saveRolePagesInternal(def.getId(), defaultRolePageKeys());
        }
    }

    private static List<String> defaultRolePageKeys() {
        return PortalPageCatalog.defaultRolePageKeys();
    }

    private PortalRole findRoleByKey(String roleKey) {
        List<PortalRole> list = roleMapper.selectList(new LambdaQueryWrapper<PortalRole>()
                .eq(PortalRole::getRoleKey, roleKey)
                .orderByAsc(PortalRole::getId));
        return list.isEmpty() ? null : list.get(0);
    }

    @Override
    @Transactional
    public Map<String, Object> createRole(String actor, String roleKey, String roleName, String description) {
        requireManager(actor);
        String name = String.valueOf(roleName == null ? "" : roleName).trim();
        if (name.isEmpty()) {
            throw new IllegalArgumentException("请填写角色名称");
        }
        String key = String.valueOf(roleKey == null ? "" : roleKey).trim().toLowerCase();
        if (key.isEmpty()) {
            key = "role_" + Long.toString(System.currentTimeMillis(), 36);
        }
        if (!key.matches("^[a-z][a-z0-9_]{1,62}$")) {
            key = "role_" + Long.toString(System.currentTimeMillis(), 36);
        }
        int guard = 0;
        while (guard++ < 8) {
            Long exists = roleMapper.selectCount(new LambdaQueryWrapper<PortalRole>().eq(PortalRole::getRoleKey, key));
            if (exists == null || exists == 0) break;
            key = "role_" + Long.toString(System.currentTimeMillis(), 36) + "_" + guard;
        }
        Long exists = roleMapper.selectCount(new LambdaQueryWrapper<PortalRole>().eq(PortalRole::getRoleKey, key));
        if (exists != null && exists > 0) {
            throw new IllegalArgumentException("角色标识生成失败，请重试");
        }
        PortalRole r = new PortalRole();
        r.setRoleKey(key);
        r.setRoleName(name);
        r.setDescription(description);
        r.setIsSystem(false);
        r.setCreatedAt(LocalDateTime.now());
        roleMapper.insert(r);
        audit(actor, "create_role", "role", String.valueOf(r.getId()),
                "新建角色 " + r.getRoleName() + " (" + r.getRoleKey() + ")", r);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", r.getId());
        m.put("roleKey", r.getRoleKey());
        m.put("roleName", r.getRoleName());
        m.put("description", r.getDescription());
        m.put("isSystem", false);
        m.put("pageKeys", Collections.emptyList());
        return m;
    }

    @Override
    @Transactional
    public void deleteRole(String actor, Long roleId) {
        requireManager(actor);
        PortalRole r = roleMapper.selectById(roleId);
        if (r == null) {
            throw new IllegalArgumentException("角色不存在");
        }
        if (Boolean.TRUE.equals(r.getIsSystem())) {
            throw new IllegalArgumentException("系统内置角色不可删除");
        }
        rolePageMapper.delete(new LambdaQueryWrapper<PortalRolePage>().eq(PortalRolePage::getRoleId, roleId));
        userRoleMapper.delete(new LambdaQueryWrapper<PortalUserRole>().eq(PortalUserRole::getRoleId, roleId));
        roleMapper.deleteById(roleId);
        fileVaultAuthService.markAuthAlignDirty(null);
        audit(actor, "delete_role", "role", String.valueOf(roleId),
                "删除角色 " + r.getRoleName() + " (" + r.getRoleKey() + ")", r);
    }

    @Override
    public List<Map<String, Object>> listRoleGroups() {
        List<PortalRoleGroup> groups = roleGroupMapper.selectList(new LambdaQueryWrapper<PortalRoleGroup>()
                .orderByAsc(PortalRoleGroup::getSortNo)
                .orderByAsc(PortalRoleGroup::getId));
        List<Map<String, Object>> out = new ArrayList<>();
        for (PortalRoleGroup g : groups) {
            out.add(toGroupMap(g));
        }
        return out;
    }

    @Override
    @Transactional
    public Map<String, Object> createRoleGroup(String actor, String groupName, String description) {
        requireManager(actor);
        String name = cleanGroupName(groupName);
        String key = newGroupKey();
        PortalRoleGroup row = new PortalRoleGroup();
        row.setGroupKey(key);
        row.setGroupName(name);
        row.setDescription(blankToNull(description));
        row.setSortNo(nextGroupSort());
        row.setCreatedAt(LocalDateTime.now());
        roleGroupMapper.insert(row);
        audit(actor, "create_role_group", "role_group", String.valueOf(row.getId()),
                "新建角色组 " + row.getGroupName(), row);
        return toGroupMap(row);
    }

    @Override
    @Transactional
    public void updateRoleGroup(String actor, Long groupId, String groupName, String description) {
        requireManager(actor);
        PortalRoleGroup row = requireGroup(groupId);
        String name = cleanGroupName(groupName);
        roleGroupMapper.update(null, new LambdaUpdateWrapper<PortalRoleGroup>()
                .eq(PortalRoleGroup::getId, row.getId())
                .set(PortalRoleGroup::getGroupName, name)
                .set(PortalRoleGroup::getDescription, blankToNull(description)));
        audit(actor, "update_role_group", "role_group", String.valueOf(row.getId()),
                "修改角色组 " + name, name);
    }

    @Override
    @Transactional
    public void deleteRoleGroup(String actor, Long groupId) {
        requireManager(actor);
        PortalRoleGroup row = requireGroup(groupId);
        roleMapper.update(null, new LambdaUpdateWrapper<PortalRole>()
                .eq(PortalRole::getGroupId, row.getId())
                .set(PortalRole::getGroupId, null));
        roleGroupMapper.deleteById(row.getId());
        audit(actor, "delete_role_group", "role_group", String.valueOf(row.getId()),
                "删除角色组 " + row.getGroupName() + "（组内角色改为未分组，权限不变）", row);
    }

    @Override
    @Transactional
    public void assignRoleGroup(String actor, Long roleId, Long groupId) {
        requireManager(actor);
        PortalRole role = roleMapper.selectById(roleId);
        if (role == null) {
            throw new IllegalArgumentException("角色不存在");
        }
        if (groupId != null) {
            requireGroup(groupId);
        }
        roleMapper.update(null, new LambdaUpdateWrapper<PortalRole>()
                .eq(PortalRole::getId, roleId)
                .set(PortalRole::getGroupId, groupId));
        audit(actor, "assign_role_group", "role", String.valueOf(roleId),
                "角色 " + role.getRoleName() + " 归入角色组 " + (groupId == null ? "未分组" : groupId),
                groupId);
    }

    private PortalRoleGroup requireGroup(Long groupId) {
        if (groupId == null) {
            throw new IllegalArgumentException("角色组不存在");
        }
        PortalRoleGroup row = roleGroupMapper.selectById(groupId);
        if (row == null) {
            throw new IllegalArgumentException("角色组不存在");
        }
        return row;
    }

    private String cleanGroupName(String groupName) {
        String name = String.valueOf(groupName == null ? "" : groupName).trim();
        if (name.isEmpty()) {
            throw new IllegalArgumentException("请填写角色组名称");
        }
        if (name.length() > 64) {
            throw new IllegalArgumentException("角色组名称过长");
        }
        return name;
    }

    private String blankToNull(String text) {
        String value = String.valueOf(text == null ? "" : text).trim();
        return value.isEmpty() || "null".equals(value) ? null : value;
    }

    private int nextGroupSort() {
        List<PortalRoleGroup> rows = roleGroupMapper.selectList(new LambdaQueryWrapper<PortalRoleGroup>()
                .orderByDesc(PortalRoleGroup::getSortNo)
                .orderByDesc(PortalRoleGroup::getId));
        if (rows.isEmpty() || rows.get(0).getSortNo() == null) {
            return 10;
        }
        return rows.get(0).getSortNo() + 10;
    }

    private String newGroupKey() {
        String key = "rg_" + Long.toString(System.currentTimeMillis(), 36);
        int guard = 0;
        while (guard++ < 8) {
            Long exists = roleGroupMapper.selectCount(new LambdaQueryWrapper<PortalRoleGroup>()
                    .eq(PortalRoleGroup::getGroupKey, key));
            if (exists == null || exists == 0) {
                return key;
            }
            key = "rg_" + Long.toString(System.currentTimeMillis(), 36) + "_" + guard;
        }
        throw new IllegalArgumentException("角色组标识生成失败，请重试");
    }

    private Map<String, Object> toGroupMap(PortalRoleGroup row) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", row.getId());
        map.put("groupKey", row.getGroupKey());
        map.put("groupName", row.getGroupName());
        map.put("description", row.getDescription());
        map.put("sortNo", row.getSortNo() == null ? 0 : row.getSortNo());
        return map;
    }

    @Override
    public List<String> getRolePageKeys(Long roleId) {
        List<PortalRolePage> rows = rolePageMapper.selectList(new LambdaQueryWrapper<PortalRolePage>()
                .eq(PortalRolePage::getRoleId, roleId)
                .eq(PortalRolePage::getCanView, true));
        return rows.stream().map(PortalRolePage::getPageKey).collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void saveRolePages(String actor, Long roleId, List<String> pageKeys) {
        requireManager(actor);
        PortalRole r = roleMapper.selectById(roleId);
        if (r == null) {
            throw new IllegalArgumentException("角色不存在");
        }
        saveRolePagesInternal(roleId, pageKeys);
        fileVaultAuthService.markAuthAlignDirty(null);
        audit(actor, "save_role_pages", "role", String.valueOf(roleId),
                "更新角色页面权限 " + r.getRoleName() + " → " + (pageKeys == null ? 0 : pageKeys.size()) + " 页",
                pageKeys);
    }

    /** 代码目录 + 菜单配置库里出现的 pageKey（菜单挂上后即可在权限矩阵落库）。 */
    private Set<String> assignablePageKeys() {
        LinkedHashSet<String> allowed = new LinkedHashSet<>(PortalPageCatalog.allAssignablePageKeys());
        if (menuConfigMapper != null) {
            try {
                MenuConfig row = menuConfigMapper.selectOne(new LambdaQueryWrapper<MenuConfig>()
                        .eq(MenuConfig::getConfigKey, "main")
                        .orderByAsc(MenuConfig::getId)
                        .last("OFFSET 0 ROWS FETCH NEXT 1 ROWS ONLY"));
                if (row != null && StringUtils.hasText(row.getConfigJson())) {
                    allowed.addAll(MenuConfigPageKeyExtractor.fromConfigJson(row.getConfigJson()));
                }
            } catch (Exception e) {
                log.warn("读取菜单配置 pageKey 失败，仅用代码目录白名单: {}", e.getMessage());
            }
        }
        return allowed;
    }

    private void saveRolePagesInternal(Long roleId, List<String> pageKeys) {
        Set<String> allowed = assignablePageKeys();
        rolePageMapper.delete(new LambdaQueryWrapper<PortalRolePage>().eq(PortalRolePage::getRoleId, roleId));
        if (pageKeys == null) {
            log.info("saveRolePages roleId={} cleared all pages", roleId);
            return;
        }
        LinkedHashSet<String> uniq = new LinkedHashSet<>();
        List<String> dropped = new ArrayList<>();
        for (String k : pageKeys) {
            String key = String.valueOf(k == null ? "" : k).trim();
            if (key.isEmpty()) continue;
            if (!allowed.contains(key)) {
                dropped.add(key);
                continue;
            }
            uniq.add(key);
        }
        if (!dropped.isEmpty()) {
            log.warn("saveRolePages roleId={} dropped unknown pageKeys={}", roleId, dropped);
        }
        for (String key : uniq) {
            PortalRolePage row = new PortalRolePage();
            row.setRoleId(roleId);
            row.setPageKey(key);
            row.setCanView(true);
            rolePageMapper.insert(row);
        }
        log.info("saveRolePages roleId={} saved={} dropped={}", roleId, uniq.size(), dropped.size());
    }

    @Override
    public List<Map<String, Object>> listUserRoleBindings() {
        ensurePortalRolesSeeded();
        List<PortalUserRole> rows = userRoleMapper.selectList(new LambdaQueryWrapper<PortalUserRole>()
                .orderByAsc(PortalUserRole::getUsername));
        Map<String, List<Long>> byUser = new LinkedHashMap<>();
        for (PortalUserRole ur : rows) {
            byUser.computeIfAbsent(ur.getUsername(), k -> new ArrayList<>()).add(ur.getRoleId());
        }
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map.Entry<String, List<Long>> e : byUser.entrySet()) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("username", e.getKey());
            m.put("roleIds", e.getValue());
            out.add(m);
        }
        return out;
    }

    @Override
    public List<Long> getUserRoleIds(String username) {
        String name = String.valueOf(username == null ? "" : username).trim();
        if (name.isEmpty()) return Collections.emptyList();
        return userRoleMapper.selectList(new LambdaQueryWrapper<PortalUserRole>().eq(PortalUserRole::getUsername, name))
                .stream().map(PortalUserRole::getRoleId).collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void saveUserRoles(String actor, String username, List<Long> roleIds) {
        requireManager(actor);
        String name = String.valueOf(username == null ? "" : username).trim();
        if (name.isEmpty()) {
            throw new IllegalArgumentException("请指定用户");
        }
        if (fileVaultAuthService.isManager(name)) {
            throw new IllegalArgumentException("超级管理员默认可见全部页面，无需分配角色");
        }
        userRoleMapper.delete(new LambdaQueryWrapper<PortalUserRole>().eq(PortalUserRole::getUsername, name));
        if (roleIds == null || roleIds.isEmpty()) {
            audit(actor, "save_user_roles", "user", name, "清空用户角色 " + name, Collections.emptyList());
            fileVaultAuthService.markAuthAlignDirty(name);
            return;
        }
        LinkedHashSet<Long> uniq = new LinkedHashSet<>(roleIds);
        for (Long roleId : uniq) {
            if (roleId == null || roleMapper.selectById(roleId) == null) continue;
            PortalUserRole ur = new PortalUserRole();
            ur.setUsername(name);
            ur.setRoleId(roleId);
            ur.setGrantedBy(actor);
            ur.setCreatedAt(LocalDateTime.now());
            userRoleMapper.insert(ur);
        }
        audit(actor, "save_user_roles", "user", name,
                "分配用户角色 " + name + " → " + uniq.size() + " 个角色", uniq);
        fileVaultAuthService.markAuthAlignDirty(name);
    }

    private void audit(String actor, String action, String targetType, String targetId,
                       String summary, Object detail) {
        if (bizAuditService == null) return;
        try {
            bizAuditService.ok(SysBizAuditService.MOD_PORTAL_RBAC, action, actor,
                    targetType, targetId, summary, detail);
        } catch (Exception ignore) {
            /* never break RBAC */
        }
    }

    @Override
    public Map<String, Object> myVisiblePages(String username) {
        ensurePortalRolesSeeded();
        String name = String.valueOf(username == null ? "" : username).trim();
        Map<String, Object> out = new LinkedHashMap<>();
        List<String> all = PortalPageCatalog.allPageKeys();
        boolean manager = StringUtils.hasText(name) && fileVaultAuthService.isManager(name);
        out.put("isManager", manager);
        if (manager) {
            out.put("pageKeys", all);
            out.put("mode", "manager_all");
            return out;
        }
        if (!portalUserExists(name)) {
            out.put("pageKeys", Collections.emptyList());
            out.put("mode", "no_user");
            return out;
        }
        List<String> keys = resolveUserPageKeys(name);
        out.put("pageKeys", keys);
        out.put("mode", getUserRoleIds(name).isEmpty() ? "default_role" : "assigned_roles");
        return out;
    }

    @Override
    public Map<String, Object> sessionAccessSummary(String username) {
        Map<String, Object> visible = myVisiblePages(username);
        Map<String, Object> out = new LinkedHashMap<>(visible);
        String name = String.valueOf(username == null ? "" : username).trim();
        List<Long> roleIds = getUserRoleIds(name);
        out.put("roleIds", roleIds);
        List<String> roleNames = new ArrayList<>();
        if (Boolean.TRUE.equals(visible.get("isManager"))) {
            roleNames.add("超级管理员");
        } else if ("no_user".equals(String.valueOf(visible.get("mode")))) {
            roleNames.add("无角色");
        } else if (roleIds.isEmpty()) {
            roleNames.add("全员默认");
        } else {
            for (Long id : roleIds) {
                if (id == null) continue;
                PortalRole r = roleMapper.selectById(id);
                if (r != null && StringUtils.hasText(r.getRoleName())) {
                    roleNames.add(r.getRoleName().trim());
                }
            }
            if (roleNames.isEmpty()) {
                roleNames.add("已分配角色");
            }
        }
        out.put("roleNames", roleNames);
        out.put("roleLabel", String.join(" / ", roleNames));
        return out;
    }

    @Override
    public boolean userHasPageKey(String username, String pageKey) {
        if (!StringUtils.hasText(pageKey)) {
            return false;
        }
        String name = String.valueOf(username == null ? "" : username).trim();
        if (!StringUtils.hasText(name)) {
            return false;
        }
        if (fileVaultAuthService.isManager(name)) {
            return true;
        }
        if (!portalUserExists(name)) {
            return false;
        }
        ensurePortalRolesSeeded();
        return resolveUserPageKeys(name).contains(pageKey.trim());
    }

    @Override
    public boolean userHasAnyRoleName(String username, String... roleNames) {
        if (!StringUtils.hasText(username) || roleNames == null || roleNames.length == 0) {
            return false;
        }
        Set<String> want = new HashSet<>();
        for (String roleName : roleNames) {
            if (StringUtils.hasText(roleName)) {
                want.add(roleName.trim());
            }
        }
        if (want.isEmpty()) {
            return false;
        }
        for (Long id : getUserRoleIds(username.trim())) {
            if (id == null) continue;
            PortalRole role = roleMapper.selectById(id);
            if (role != null && StringUtils.hasText(role.getRoleName()) && want.contains(role.getRoleName().trim())) {
                return true;
            }
        }
        return false;
    }

    /** 系统用户表里没有这个姓名。飞书未对上人时不落用户，因此没有角色、也没有页面。 */
    private boolean portalUserExists(String username) {
        if (!StringUtils.hasText(username) || fileVaultUserMapper == null) {
            return false;
        }
        FileVaultUser user = fileVaultUserMapper.selectByUsername(username.trim());
        return user != null;
    }

    private List<String> resolveUserPageKeys(String name) {
        List<Long> roleIds = getUserRoleIds(name);
        if (roleIds.isEmpty()) {
            PortalRole def = findRoleByKey("default");
            return def == null ? defaultRolePageKeys() : getRolePageKeys(def.getId());
        }
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        for (Long roleId : roleIds) {
            keys.addAll(getRolePageKeys(roleId));
        }
        return new ArrayList<>(keys);
    }
}
