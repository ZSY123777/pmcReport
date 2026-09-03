package com.poi.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.poi.entity.PortalRole;
import com.poi.entity.PortalRolePage;
import com.poi.entity.PortalUserRole;
import com.poi.mapper.PortalRoleMapper;
import com.poi.mapper.PortalRolePageMapper;
import com.poi.mapper.PortalUserRoleMapper;
import com.poi.portal.PortalPageCatalog;
import com.poi.service.FileVaultAuthService;
import com.poi.service.PortalAccessService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class PortalAccessServiceImpl implements PortalAccessService {

    @Autowired
    private PortalRoleMapper roleMapper;
    @Autowired
    private PortalRolePageMapper rolePageMapper;
    @Autowired
    private PortalUserRoleMapper userRoleMapper;
    @Autowired
    private FileVaultAuthService fileVaultAuthService;

    private void requireManager(String actor) {
        if (!StringUtils.hasText(actor) || !fileVaultAuthService.isManager(actor.trim())) {
            throw new IllegalArgumentException("无权管理页面可见性，仅超级管理员可操作");
        }
    }

    private static final String PVA_UPLOAD_PAGE = "pvaUpload";
    private static final List<String> PVA_PAGE_KEYS = Arrays.asList(
            "pvaUpload", "pvaReport", "pvaDashboard", "pvaProjectList");
    private static final List<String> PVA_VIEW_PAGE_KEYS = Arrays.asList(
            "pvaReport", "pvaDashboard", "pvaProjectList");
    private static final List<String> PVA_UPLOAD_USERS = Arrays.asList("赵永晓", "admin");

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
            m.put("pageKeys", getRolePageKeys(r.getId()));
            out.add(m);
        }
        return out;
    }

    /** 首次保证 default / 项目价值分析 角色存在。查询/看板/清单全员可见；原始表上传只给赵永晓、admin。 */
    private void ensurePortalRolesSeeded() {
        ensureDefaultRoleSeeded();
        ensurePvaRoleSeeded();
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
            return;
        }
        List<String> have = getRolePageKeys(def.getId());
        List<String> next = new ArrayList<String>(have);
        boolean changed = false;
        for (String key : PVA_VIEW_PAGE_KEYS) {
            if (!next.contains(key)) {
                next.add(key);
                changed = true;
            }
        }
        if (next.remove(PVA_UPLOAD_PAGE)) {
            changed = true;
        }
        if (changed) {
            saveRolePagesInternal(def.getId(), next);
        }
    }

    private void ensurePvaRoleSeeded() {
        PortalRole pva = findRoleByKey("pva");
        if (pva == null) {
            pva = new PortalRole();
            pva.setRoleKey("pva");
            pva.setRoleName("项目价值分析");
            pva.setDescription("原始表上传、数据查询、看板、项目清单；可挂到指定用户");
            pva.setIsSystem(true);
            pva.setCreatedAt(LocalDateTime.now());
            roleMapper.insert(pva);
        }
        Long count = rolePageMapper.selectCount(
                new LambdaQueryWrapper<PortalRolePage>().eq(PortalRolePage::getRoleId, pva.getId()));
        if (count == null || count == 0) {
            saveRolePagesInternal(pva.getId(), PVA_PAGE_KEYS);
            return;
        }
        List<String> have = getRolePageKeys(pva.getId());
        List<String> next = new ArrayList<String>(have);
        boolean missing = false;
        for (String key : PVA_PAGE_KEYS) {
            if (!next.contains(key)) {
                next.add(key);
                missing = true;
            }
        }
        if (missing) {
            saveRolePagesInternal(pva.getId(), next);
        }
    }

    private static List<String> defaultRolePageKeys() {
        List<String> keys = new ArrayList<String>(PortalPageCatalog.allPageKeys());
        keys.remove(PVA_UPLOAD_PAGE);
        return keys;
    }

    private static boolean canOpenPvaUpload(String username) {
        String name = username == null ? "" : username.trim();
        if (name.isEmpty()) {
            return false;
        }
        for (String allow : PVA_UPLOAD_USERS) {
            if (allow.equalsIgnoreCase(name)) {
                return true;
            }
        }
        return false;
    }

    private static List<String> withPvaPages(List<String> keys, String username) {
        LinkedHashSet<String> out = new LinkedHashSet<String>();
        if (keys != null) {
            out.addAll(keys);
        }
        out.addAll(PVA_VIEW_PAGE_KEYS);
        if (canOpenPvaUpload(username)) {
            out.add(PVA_UPLOAD_PAGE);
        } else {
            out.remove(PVA_UPLOAD_PAGE);
        }
        return new ArrayList<String>(out);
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
    }

    private void saveRolePagesInternal(Long roleId, List<String> pageKeys) {
        Set<String> allowed = new HashSet<>(PortalPageCatalog.allPageKeys());
        rolePageMapper.delete(new LambdaQueryWrapper<PortalRolePage>().eq(PortalRolePage::getRoleId, roleId));
        if (pageKeys == null) return;
        LinkedHashSet<String> uniq = new LinkedHashSet<>();
        for (String k : pageKeys) {
            String key = String.valueOf(k == null ? "" : k).trim();
            if (key.isEmpty() || !allowed.contains(key)) continue;
            uniq.add(key);
        }
        for (String key : uniq) {
            PortalRolePage row = new PortalRolePage();
            row.setRoleId(roleId);
            row.setPageKey(key);
            row.setCanView(true);
            rolePageMapper.insert(row);
        }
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
            out.put("pageKeys", withPvaPages(all, name));
            out.put("mode", "manager_all");
            return out;
        }
        List<Long> roleIds = getUserRoleIds(name);
        if (roleIds.isEmpty()) {
            // 未分配角色：走 default 角色（全员默认）
            PortalRole def = findRoleByKey("default");
            List<String> keys = def == null ? defaultRolePageKeys() : getRolePageKeys(def.getId());
            out.put("pageKeys", withPvaPages(keys, name));
            out.put("mode", "default_role");
            return out;
        }
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        for (Long roleId : roleIds) {
            keys.addAll(getRolePageKeys(roleId));
        }
        out.put("pageKeys", withPvaPages(new ArrayList<>(keys), name));
        out.put("mode", "assigned_roles");
        return out;
    }
}
