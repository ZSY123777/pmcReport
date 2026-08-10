package com.poi.service;

import com.poi.entity.FileVaultItem;
import org.springframework.util.StringUtils;

/**
 * 文件库条目权限：超级管理员全部可操作；普通用户仅可操作自己上传的条目。
 */
public final class FileVaultItemPermission {

    private FileVaultItemPermission() {
    }

    public static boolean canManage(String actorUsername, boolean actorIsManager, FileVaultItem item) {
        if (actorIsManager) {
            return true;
        }
        if (!StringUtils.hasText(actorUsername) || item == null) {
            return false;
        }
        String owner = item.getOwnerUsername();
        if (!StringUtils.hasText(owner)) {
            return false;
        }
        return actorUsername.trim().equals(owner.trim());
    }

    public static boolean canManage(String actorUsername, boolean actorIsManager, String ownerUsername) {
        if (actorIsManager) {
            return true;
        }
        if (!StringUtils.hasText(actorUsername) || !StringUtils.hasText(ownerUsername)) {
            return false;
        }
        return actorUsername.trim().equals(ownerUsername.trim());
    }

    public static void requireManage(String actorUsername, boolean actorIsManager, FileVaultItem item) {
        if (!canManage(actorUsername, actorIsManager, item)) {
            throw new IllegalArgumentException("无权操作此文件，仅上传者本人或超级管理员可归类、覆盖、删除");
        }
    }
}
