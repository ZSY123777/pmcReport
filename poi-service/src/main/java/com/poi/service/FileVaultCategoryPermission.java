package com.poi.service;

import com.poi.entity.FileVaultCategory;
import com.poi.entity.FileVaultCategoryAcl;
import com.poi.entity.FileVaultItem;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 文件库目录级权限：超级管理员、目录创建者、ACL 授权用户。
 * 「未分类」及无创建者的旧目录沿用文件上传者规则。
 */
public final class FileVaultCategoryPermission {

    private FileVaultCategoryPermission() {
    }

    public static boolean isCategoryOwner(String actorUsername, FileVaultCategory category) {
        if (!StringUtils.hasText(actorUsername) || category == null) {
            return false;
        }
        String owner = category.getOwnerUsername();
        return StringUtils.hasText(owner) && actorUsername.trim().equalsIgnoreCase(owner.trim());
    }

    public static boolean isLegacyOpenCategory(FileVaultCategory category) {
        return category != null && !StringUtils.hasText(category.getOwnerUsername());
    }

    public static Map<String, Boolean> resolveCategoryPermissions(String actorUsername, boolean actorIsManager,
                                                                   FileVaultCategory category,
                                                                   FileVaultCategoryAcl acl) {
        Map<String, Boolean> p = emptyPermissions();
        if (category == null) {
            return p;
        }
        if (actorIsManager) {
            return managerPermissions(isCategoryOwner(actorUsername, category));
        }
        if (isCategoryOwner(actorUsername, category)) {
            return fullPermissions(true);
        }
        if (isLegacyOpenCategory(category)) {
            p.put("canAccess", true);
            p.put("canUpload", true);
            p.put("canDownload", true);
            p.put("canMove", false);
            p.put("canReplace", false);
            p.put("canDelete", false);
            p.put("canCopy", false);
            p.put("canManageAcl", false);
            p.put("isOwner", false);
            p.put("isManager", false);
            return p;
        }
        if (acl == null) {
            return p;
        }
        p.put("canAccess", true);
        p.put("canUpload", false);
        p.put("canDownload", true);
        p.put("canMove", false);
        p.put("canReplace", false);
        p.put("canDelete", false);
        p.put("canCopy", false);
        p.put("canManageAcl", false);
        p.put("isOwner", false);
        p.put("isManager", false);
        return p;
    }

    /** 未分类：管理员全权；其余用户沿用文件上传者规则 */
    public static Map<String, Boolean> uncategorizedPermissions(String actorUsername, boolean actorIsManager,
                                                                 FileVaultItem item) {
        if (actorIsManager) {
            Map<String, Boolean> p = managerPermissions(false);
            p.put("canManageAcl", false);
            return p;
        }
        Map<String, Boolean> p = emptyPermissions();
        p.put("canAccess", true);
        p.put("canUpload", true);
        p.put("canDownload", true);
        boolean canManage = FileVaultItemPermission.canManage(actorUsername, false, item);
        p.put("canMove", canManage);
        p.put("canReplace", canManage);
        p.put("canDelete", canManage);
        p.put("canCopy", canManage);
        p.put("canManageAcl", false);
        p.put("isOwner", false);
        p.put("isManager", false);
        return p;
    }

    /** 目录内文件：创建者/管理员全权；其余按 ACL；旧目录无创建者时看文件上传者 */
    public static Map<String, Boolean> itemPermissionsInCategory(String actorUsername, boolean actorIsManager,
                                                                  FileVaultCategory category,
                                                                  FileVaultCategoryAcl acl,
                                                                  FileVaultItem item) {
        if (category != null && actorIsManager) {
            return managerPermissions(isCategoryOwner(actorUsername, category));
        }
        if (category != null && isCategoryOwner(actorUsername, category)) {
            Map<String, Boolean> p = fullPermissions(true);
            applyItemDeleteRule(actorUsername, actorIsManager, item, p);
            return p;
        }
        Map<String, Boolean> cat = resolveCategoryPermissions(actorUsername, actorIsManager, category, acl);
        if (!Boolean.TRUE.equals(cat.get("canAccess"))) {
            return emptyPermissions();
        }
        Map<String, Boolean> p = new LinkedHashMap<>(cat);
        if (isLegacyOpenCategory(category)) {
            boolean canManage = FileVaultItemPermission.canManage(actorUsername, actorIsManager, item);
            p.put("canMove", canManage);
            p.put("canReplace", canManage);
            p.put("canDelete", canManage);
            p.put("canCopy", canManage);
        }
        applyItemDeleteRule(actorUsername, actorIsManager, item, p);
        return p;
    }

    /** 删除仅上传者本人或超级管理员；目录 ACL 的 canDelete 不参与文件删除 */
    private static void applyItemDeleteRule(String actorUsername, boolean actorIsManager,
                                            FileVaultItem item, Map<String, Boolean> p) {
        if (p == null || item == null) {
            return;
        }
        p.put("canDelete", FileVaultItemPermission.canManage(actorUsername, actorIsManager, item));
    }

    public static void requireAccess(Map<String, Boolean> perms) {
        if (perms == null || !Boolean.TRUE.equals(perms.get("canAccess"))) {
            throw new IllegalArgumentException("无权访问此目录");
        }
    }

    public static void requireUpload(Map<String, Boolean> perms) {
        requireAccess(perms);
        if (!Boolean.TRUE.equals(perms.get("canUpload"))) {
            throw new IllegalArgumentException("无权在此目录上传");
        }
    }

    public static void requireDownload(Map<String, Boolean> perms) {
        requireAccess(perms);
        if (!Boolean.TRUE.equals(perms.get("canDownload"))) {
            throw new IllegalArgumentException("无权下载此目录下的文件");
        }
    }

    public static void requireClassify(Map<String, Boolean> perms) {
        requireAccess(perms);
        if (!Boolean.TRUE.equals(perms.get("canMove"))) {
            throw new IllegalArgumentException("无权归类此目录下的文件");
        }
    }

    public static void requireReplace(Map<String, Boolean> perms) {
        requireAccess(perms);
        if (!Boolean.TRUE.equals(perms.get("canReplace"))) {
            throw new IllegalArgumentException("无权覆盖此目录下的文件");
        }
    }

    public static void requireDelete(Map<String, Boolean> perms) {
        requireAccess(perms);
        if (!Boolean.TRUE.equals(perms.get("canDelete"))) {
            throw new IllegalArgumentException("无权删除此目录下的文件");
        }
    }

    public static void requireCopy(Map<String, Boolean> perms) {
        requireAccess(perms);
        if (!Boolean.TRUE.equals(perms.get("canCopy"))) {
            throw new IllegalArgumentException("无权复制此目录下的文件");
        }
    }

    public static void requireManageAcl(String actorUsername, boolean actorIsManager, FileVaultCategory category) {
        if (actorIsManager || isCategoryOwner(actorUsername, category)) {
            return;
        }
        throw new IllegalArgumentException("仅目录创建者或超级管理员可管理授权");
    }

    public static void requireDeleteCategory(String actorUsername, boolean actorIsManager, FileVaultCategory category) {
        if (actorIsManager || isCategoryOwner(actorUsername, category)) {
            return;
        }
        if (isLegacyOpenCategory(category)) {
            throw new IllegalArgumentException("仅超级管理员可删除此目录");
        }
        throw new IllegalArgumentException("仅目录创建者或超级管理员可删除目录");
    }

    public static Map<String, Boolean> emptyPermissions() {
        Map<String, Boolean> p = new LinkedHashMap<>();
        p.put("canAccess", false);
        p.put("canUpload", false);
        p.put("canDownload", false);
        p.put("canMove", false);
        p.put("canReplace", false);
        p.put("canDelete", false);
        p.put("canCopy", false);
        p.put("canManageAcl", false);
        p.put("isOwner", false);
        p.put("isManager", false);
        return p;
    }

    /** 超级管理员：全部目录可管理；isOwner 仅表示是否为目录创建者 */
    public static Map<String, Boolean> managerPermissions(boolean isOwner) {
        Map<String, Boolean> p = fullPermissions(isOwner);
        p.put("isManager", true);
        return p;
    }

    public static Map<String, Boolean> fullPermissions(boolean isOwner) {
        Map<String, Boolean> p = new LinkedHashMap<>();
        p.put("canAccess", true);
        p.put("canUpload", true);
        p.put("canDownload", true);
        p.put("canMove", true);
        p.put("canReplace", true);
        p.put("canDelete", true);
        p.put("canCopy", true);
        p.put("canManageAcl", true);
        p.put("isOwner", isOwner);
        p.put("isManager", false);
        return p;
    }

    private static boolean bool(Boolean v) {
        return Boolean.TRUE.equals(v);
    }
}
