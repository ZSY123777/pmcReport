package com.poi.outth;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.poi.entity.OutThPageAdmin;
import com.poi.entity.OutThRolePermConfig;
import com.poi.mapper.OutThPageAdminMapper;
import com.poi.mapper.OutThRolePermConfigMapper;
import com.poi.service.FileVaultAuthService;
import com.poi.service.PortalAccessService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/**
 * OutTH 角色权限矩阵：DB 单行配置 + 代码默认回退。
 * 超级管理员就是权限矩阵里的「超管」或「超级管理员」，始终全开。
 */
@Slf4j
@Service
public class OutThRolePermissionService {

    public static final String ROLE_PMC = "pmc";
    public static final String ROLE_MATERIAL_ADMIN = "material_admin";
    public static final String ROLE_VIEWER = "viewer";
    public static final String ROLE_SUPER_ADMIN = "super_admin";

    public static final String P_CREATE_MATERIAL = "createMaterial";
    public static final String P_CREATE_FORM_FROM_MATERIALS = "createFormFromMaterials";
    public static final String P_FORM_EDIT = "formEdit";
    public static final String P_EDIT_URGENCY = "editUrgency";
    public static final String P_DELETE = "delete";
    public static final String P_CHANGE_STATUS = "changeStatus";
    public static final String P_SPLIT_MERGE = "splitMerge";
    public static final String P_EXTENDED_ENTRY = "extendedEntry";
    public static final String P_ACCESS_TODO = "accessTodo";
    public static final String P_VIEW_BLOCKED = "viewBlocked";
    public static final String P_EDIT_BLOCKED = "editBlocked";
    public static final String P_VIEW_CUSTOMS = "viewCustoms";
    public static final String P_EDIT_CUSTOMS = "editCustoms";
    public static final String P_VIEW_WAREHOUSE = "viewWarehouse";
    public static final String P_EDIT_WAREHOUSE = "editWarehouse";
    public static final String P_ACCESS_FILES = "accessFiles";
    public static final String P_EXPORT = "export";

    /** 旧版合并权限（读库迁移用） */
    private static final String LEGACY_MAINTAIN_BLOCKED_WAREHOUSE = "maintainBlockedWarehouse";
    private static final String LEGACY_MAINTAIN_CUSTOMS = "maintainCustoms";

    private static final List<String> CONFIGURABLE_ROLES = List.of(ROLE_PMC, ROLE_MATERIAL_ADMIN, ROLE_VIEWER);

    private static final List<Map<String, String>> CATALOG = List.of(
            entry(P_CREATE_MATERIAL, "新增物料"),
            entry(P_CREATE_FORM_FROM_MATERIALS, "从物料建单"),
            entry(P_FORM_EDIT, "编辑表单 / 明细"),
            entry(P_EDIT_URGENCY, "修改紧急程度"),
            entry(P_DELETE, "删除单据 / 物料"),
            entry(P_CHANGE_STATUS, "更改状态"),
            entry(P_SPLIT_MERGE, "拆单 / 合单"),
            entry(P_EXTENDED_ENTRY, "扩展录入"),
            entry(P_ACCESS_TODO, "重点待办"),
            entry(P_VIEW_BLOCKED, "暂时无法出口 · 查看"),
            entry(P_EDIT_BLOCKED, "暂时无法出口 · 编辑"),
            entry(P_VIEW_CUSTOMS, "报关资料 · 查看"),
            entry(P_EDIT_CUSTOMS, "报关资料 · 编辑"),
            entry(P_VIEW_WAREHOUSE, "仓位 · 查看"),
            entry(P_EDIT_WAREHOUSE, "仓位 · 编辑"),
            entry(P_ACCESS_FILES, "文件记录"),
            entry(P_EXPORT, "导出")
    );

    private static final Set<String> PERMISSION_KEYS;
    static {
        java.util.LinkedHashSet<String> keys = new java.util.LinkedHashSet<String>();
        for (Map<String, String> e : CATALOG) {
            keys.add(e.get("key"));
        }
        PERMISSION_KEYS = Collections.unmodifiableSet(keys);
    }

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final AtomicReference<Map<String, Map<String, Boolean>>> cachedMatrix = new AtomicReference<Map<String, Map<String, Boolean>>>();

    @Autowired
    private OutThRolePermConfigMapper configMapper;
    @Autowired
    private OutThPageAdminMapper outThPageAdminMapper;
    @Autowired
    private FileVaultAuthService fileVaultAuthService;
    @Autowired
    private PortalAccessService portalAccessService;

    private static Map<String, String> entry(String key, String label) {
        Map<String, String> m = new LinkedHashMap<String, String>();
        m.put("key", key);
        m.put("label", label);
        return m;
    }

    public static Map<String, Map<String, Boolean>> defaultMatrix() {
        Map<String, Map<String, Boolean>> matrix = new LinkedHashMap<String, Map<String, Boolean>>();
        // PMC：可看报关；暂时无法出口/仓位可看可改；报关不可改
        matrix.put(ROLE_PMC, roleFlags(
                true, true, true, true, true,
                false, false, false, false,
                true, true,
                true, false,
                true, true,
                false, true
        ));
        matrix.put(ROLE_MATERIAL_ADMIN, roleFlags(
                false, true, true, false, false,
                true, true, true, true,
                true, true,
                true, true,
                true, true,
                true, true
        ));
        matrix.put(ROLE_VIEWER, roleFlags(
                false, false, false, false, false,
                false, false, false, false,
                false, false,
                false, false,
                false, false,
                false, false
        ));
        return matrix;
    }

    private static Map<String, Boolean> roleFlags(
            boolean createMaterial, boolean createFormFromMaterials, boolean formEdit, boolean editUrgency, boolean delete,
            boolean changeStatus, boolean splitMerge, boolean extendedEntry, boolean accessTodo,
            boolean viewBlocked, boolean editBlocked,
            boolean viewCustoms, boolean editCustoms,
            boolean viewWarehouse, boolean editWarehouse,
            boolean accessFiles, boolean export) {
        Map<String, Boolean> m = new LinkedHashMap<String, Boolean>();
        m.put(P_CREATE_MATERIAL, createMaterial);
        m.put(P_CREATE_FORM_FROM_MATERIALS, createFormFromMaterials);
        m.put(P_FORM_EDIT, formEdit);
        m.put(P_EDIT_URGENCY, editUrgency);
        m.put(P_DELETE, delete);
        m.put(P_CHANGE_STATUS, changeStatus);
        m.put(P_SPLIT_MERGE, splitMerge);
        m.put(P_EXTENDED_ENTRY, extendedEntry);
        m.put(P_ACCESS_TODO, accessTodo);
        m.put(P_VIEW_BLOCKED, viewBlocked);
        m.put(P_EDIT_BLOCKED, editBlocked);
        m.put(P_VIEW_CUSTOMS, viewCustoms);
        m.put(P_EDIT_CUSTOMS, editCustoms);
        m.put(P_VIEW_WAREHOUSE, viewWarehouse);
        m.put(P_EDIT_WAREHOUSE, editWarehouse);
        m.put(P_ACCESS_FILES, accessFiles);
        m.put(P_EXPORT, export);
        return m;
    }

    public List<Map<String, String>> catalog() {
        return CATALOG;
    }

    public List<String> configurableRoles() {
        return CONFIGURABLE_ROLES;
    }

    /** 当前生效矩阵（合并默认，保证 key 齐全） */
    public Map<String, Map<String, Boolean>> effectiveMatrix() {
        Map<String, Map<String, Boolean>> cached = cachedMatrix.get();
        if (cached != null) return deepCopy(cached);
        Map<String, Map<String, Boolean>> loaded = loadAndMerge();
        cachedMatrix.set(loaded);
        return deepCopy(loaded);
    }

    public void invalidateCache() {
        cachedMatrix.set(null);
    }

    public Map<String, Object> getConfigView() {
        Map<String, Object> out = new LinkedHashMap<String, Object>();
        out.put("catalog", catalog());
        out.put("roles", configurableRoles());
        out.put("matrix", effectiveMatrix());
        out.put("defaults", defaultMatrix());
        OutThRolePermConfig row = safeSelect();
        out.put("updatedBy", row == null ? "" : s(row.getUpdatedBy()));
        out.put("updatedAt", row == null || row.getUpdatedAt() == null ? ""
                : row.getUpdatedAt().toString().replace('T', ' ').substring(0, Math.min(19, row.getUpdatedAt().toString().length())));
        return out;
    }

    public Map<String, Object> saveMatrix(Map<String, Object> rawMatrix, String actorUsername) {
        Map<String, Map<String, Boolean>> normalized = normalizeIncoming(rawMatrix);
        // 勾了编辑则自动具备查看
        ensureEditImpliesView(normalized);
        String json;
        try {
            json = objectMapper.writeValueAsString(normalized);
        } catch (Exception e) {
            throw new IllegalArgumentException("权限矩阵序列化失败");
        }
        OutThRolePermConfig existing = safeSelect();
        LocalDateTime now = LocalDateTime.now();
        if (existing == null) {
            OutThRolePermConfig row = new OutThRolePermConfig();
            row.setId(1);
            row.setMatrixJson(json);
            row.setUpdatedBy(s(actorUsername));
            row.setUpdatedAt(now);
            try {
                configMapper.insert(row);
            } catch (Exception e) {
                log.warn("insert out_th_role_perm_config failed: {}", e.getMessage());
                throw new IllegalArgumentException("保存失败：请先执行角色权限矩阵表 SQL 补丁");
            }
        } else {
            existing.setMatrixJson(json);
            existing.setUpdatedBy(s(actorUsername));
            existing.setUpdatedAt(now);
            configMapper.updateById(existing);
        }
        cachedMatrix.set(deepCopy(normalized));
        try {
            fileVaultAuthService.markAuthAlignDirty(null);
        } catch (Exception e) {
            log.warn("外发泰国权限保存后标记会话对齐失败: {}", e.getMessage());
        }
        return getConfigView();
    }

    /** 权限矩阵里名称是「超管」或「超级管理员」的系统角色。 */
    public boolean hasFrameworkSuperRole(String username) {
        String actor = s(username);
        if (actor.isEmpty() || portalAccessService == null) return false;
        try {
            return portalAccessService.userHasAnyRoleName(actor, "超管", "超级管理员");
        } catch (Exception e) {
            log.warn("读取系统角色失败: {}", e.getMessage());
            return false;
        }
    }

    public boolean isSuperAdmin(String username) {
        String actor = s(username);
        if (actor.isEmpty()) return false;
        if (ROLE_SUPER_ADMIN.equals(getRoleCode(actor))) return true;
        return hasFrameworkSuperRole(actor);
    }

    public String getRoleCode(String username) {
        String actor = s(username);
        if (actor.isEmpty()) return "";
        OutThPageAdmin row = outThPageAdminMapper.selectFirstByUsername(actor);
        if (row == null) return "";
        return normalizeRoleCode(row.getRoleCode());
    }

    public boolean hasPermission(String username, String permissionKey) {
        String actor = s(username);
        String key = s(permissionKey);
        if (actor.isEmpty() || key.isEmpty() || !PERMISSION_KEYS.contains(key)) return false;
        if (isSuperAdmin(actor)) return true;
        String role = getRoleCode(actor);
        if (role.isEmpty()) return false;
        if (ROLE_SUPER_ADMIN.equals(role)) return true;
        Map<String, Boolean> flags = effectiveMatrix().get(role);
        if (flags == null) return false;
        if (Boolean.TRUE.equals(flags.get(key))) return true;
        // 编辑隐含查看
        if (P_VIEW_BLOCKED.equals(key)) return Boolean.TRUE.equals(flags.get(P_EDIT_BLOCKED));
        if (P_VIEW_CUSTOMS.equals(key)) return Boolean.TRUE.equals(flags.get(P_EDIT_CUSTOMS));
        if (P_VIEW_WAREHOUSE.equals(key)) return Boolean.TRUE.equals(flags.get(P_EDIT_WAREHOUSE));
        return false;
    }

    public Map<String, Boolean> permissionsForUser(String username) {
        Map<String, Boolean> out = new LinkedHashMap<String, Boolean>();
        for (String key : PERMISSION_KEYS) {
            out.put(key, hasPermission(username, key));
        }
        return out;
    }

    private Map<String, Map<String, Boolean>> loadAndMerge() {
        Map<String, Map<String, Boolean>> defaults = defaultMatrix();
        OutThRolePermConfig row = safeSelect();
        if (row == null || !StringUtils.hasText(row.getMatrixJson())) {
            return defaults;
        }
        try {
            Map<String, Map<String, Boolean>> parsed = objectMapper.readValue(
                    row.getMatrixJson(),
                    new TypeReference<Map<String, Map<String, Boolean>>>() {});
            return mergeWithDefaults(defaults, parsed);
        } catch (Exception e) {
            log.warn("parse out_th_role_perm_config failed, using defaults: {}", e.getMessage());
            return defaults;
        }
    }

    private OutThRolePermConfig safeSelect() {
        try {
            return configMapper.selectConfig();
        } catch (Exception e) {
            log.debug("out_th_role_perm_config unavailable: {}", e.getMessage());
            return null;
        }
    }

    private Map<String, Map<String, Boolean>> normalizeIncoming(Map<String, Object> raw) {
        if (raw == null || raw.isEmpty()) {
            throw new IllegalArgumentException("请提交权限矩阵");
        }
        Map<String, Map<String, Boolean>> defaults = defaultMatrix();
        Map<String, Map<String, Boolean>> out = new LinkedHashMap<String, Map<String, Boolean>>();
        for (String role : CONFIGURABLE_ROLES) {
            Object roleRaw = raw.get(role);
            Map<String, Boolean> flags = new LinkedHashMap<String, Boolean>(defaults.get(role));
            if (roleRaw instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> map = (Map<String, Object>) roleRaw;
                migrateLegacyKeys(map, flags);
                for (String key : PERMISSION_KEYS) {
                    Object v = map.get(key);
                    if (v instanceof Boolean) {
                        flags.put(key, (Boolean) v);
                    } else if (v != null) {
                        flags.put(key, Boolean.parseBoolean(String.valueOf(v)));
                    }
                }
            }
            out.put(role, flags);
        }
        return out;
    }

    private static void migrateLegacyKeys(Map<String, Object> map, Map<String, Boolean> flags) {
        if (map == null) return;
        Object legacyBw = map.get(LEGACY_MAINTAIN_BLOCKED_WAREHOUSE);
        if (legacyBw != null && !map.containsKey(P_VIEW_BLOCKED) && !map.containsKey(P_EDIT_BLOCKED)) {
            boolean on = legacyBw instanceof Boolean ? (Boolean) legacyBw : Boolean.parseBoolean(String.valueOf(legacyBw));
            flags.put(P_VIEW_BLOCKED, on);
            flags.put(P_EDIT_BLOCKED, on);
            flags.put(P_VIEW_WAREHOUSE, on);
            flags.put(P_EDIT_WAREHOUSE, on);
        }
        Object legacyCustoms = map.get(LEGACY_MAINTAIN_CUSTOMS);
        if (legacyCustoms != null && !map.containsKey(P_VIEW_CUSTOMS) && !map.containsKey(P_EDIT_CUSTOMS)) {
            boolean on = legacyCustoms instanceof Boolean ? (Boolean) legacyCustoms
                    : Boolean.parseBoolean(String.valueOf(legacyCustoms));
            if (on) {
                flags.put(P_VIEW_CUSTOMS, true);
                flags.put(P_EDIT_CUSTOMS, true);
            } else {
                // 旧版「不可维护」只关掉编辑；查看沿用默认（PMC 默认可看）
                flags.put(P_EDIT_CUSTOMS, false);
            }
        }
    }

    private static void ensureEditImpliesView(Map<String, Map<String, Boolean>> matrix) {
        if (matrix == null) return;
        for (Map<String, Boolean> flags : matrix.values()) {
            if (flags == null) continue;
            if (Boolean.TRUE.equals(flags.get(P_EDIT_BLOCKED))) flags.put(P_VIEW_BLOCKED, true);
            if (Boolean.TRUE.equals(flags.get(P_EDIT_CUSTOMS))) flags.put(P_VIEW_CUSTOMS, true);
            if (Boolean.TRUE.equals(flags.get(P_EDIT_WAREHOUSE))) flags.put(P_VIEW_WAREHOUSE, true);
        }
    }

    private static Map<String, Map<String, Boolean>> mergeWithDefaults(
            Map<String, Map<String, Boolean>> defaults,
            Map<String, Map<String, Boolean>> parsed) {
        Map<String, Map<String, Boolean>> out = new LinkedHashMap<String, Map<String, Boolean>>();
        for (String role : CONFIGURABLE_ROLES) {
            Map<String, Boolean> base = new LinkedHashMap<String, Boolean>(defaults.get(role));
            Map<String, Boolean> overlay = parsed == null ? null : parsed.get(role);
            if (overlay != null) {
                // 旧 key 迁移（仅当新 key 均未出现时）
                Map<String, Object> asObj = new LinkedHashMap<String, Object>();
                for (Map.Entry<String, Boolean> e : overlay.entrySet()) {
                    asObj.put(e.getKey(), e.getValue());
                }
                migrateLegacyKeys(asObj, base);
                for (String key : PERMISSION_KEYS) {
                    if (overlay.containsKey(key) && overlay.get(key) != null) {
                        base.put(key, Boolean.TRUE.equals(overlay.get(key)));
                    }
                }
            }
            out.put(role, base);
        }
        ensureEditImpliesView(out);
        return out;
    }

    private static Map<String, Map<String, Boolean>> deepCopy(Map<String, Map<String, Boolean>> src) {
        Map<String, Map<String, Boolean>> out = new LinkedHashMap<String, Map<String, Boolean>>();
        if (src == null) return out;
        for (Map.Entry<String, Map<String, Boolean>> e : src.entrySet()) {
            out.put(e.getKey(), e.getValue() == null ? new LinkedHashMap<String, Boolean>()
                    : new LinkedHashMap<String, Boolean>(e.getValue()));
        }
        return out;
    }

    public static String normalizeRoleCode(String raw) {
        String code = s(raw).toLowerCase();
        if (ROLE_PMC.equals(code)) return ROLE_PMC;
        if (ROLE_MATERIAL_ADMIN.equals(code)) return ROLE_MATERIAL_ADMIN;
        if (ROLE_SUPER_ADMIN.equals(code)) return ROLE_SUPER_ADMIN;
        if (ROLE_VIEWER.equals(code)) return ROLE_VIEWER;
        if (code.isEmpty()) return "";
        return ROLE_MATERIAL_ADMIN;
    }

    private static String s(Object v) {
        return v == null ? "" : String.valueOf(v).trim();
    }
}
