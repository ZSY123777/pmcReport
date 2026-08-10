package com.poi.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.poi.entity.FileVaultCategory;
import com.poi.entity.FileVaultCategoryAcl;
import com.poi.entity.FileVaultItem;
import com.poi.entity.FileVaultUser;
import com.poi.entity.FileVaultVersion;
import com.poi.entity.FileVaultOperationLog;
import com.poi.mapper.FileVaultOperationLogMapper;
import com.poi.mapper.FileVaultCategoryAclMapper;
import com.poi.mapper.FileVaultCategoryMapper;
import com.poi.mapper.FileVaultItemMapper;
import com.poi.mapper.FileVaultUserMapper;
import com.poi.mapper.FileVaultVersionMapper;
import com.poi.service.FileVaultAuthService;
import com.poi.service.FileVaultCategoryPermission;
import com.poi.service.FileVaultItemPermission;
import com.poi.service.FileVaultService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.time.LocalDateTime;
import java.util.*;

@Slf4j
@Service
public class FileVaultServiceImpl implements FileVaultService {

    @Autowired
    private FileVaultCategoryMapper categoryMapper;

    @Autowired
    private FileVaultOperationLogMapper operationLogMapper;

    @Autowired
    private FileVaultCategoryAclMapper categoryAclMapper;

    @Autowired
    private FileVaultItemMapper itemMapper;

    @Autowired
    private FileVaultVersionMapper versionMapper;

    @Autowired
    private FileVaultUserMapper userMapper;

    @Autowired
    private FileVaultAuthService fileVaultAuthService;

    @Override
    public Map<String, Object> listCategoryTabs(String actorUsername, boolean actorIsManager) {
        Map<String, Object> result = new LinkedHashMap<>();
        Map<String, Object> uncategorized = new LinkedHashMap<>();
        uncategorized.put("id", 0L);
        uncategorized.put("name", UNCATEGORIZED_NAME);
        uncategorized.put("builtin", true);
        uncategorized.put("itemCount", categoryMapper.countUncategorizedItems());
        uncategorized.put("permissions", FileVaultCategoryPermission.uncategorizedPermissions(actorUsername, actorIsManager, null));
        result.put("uncategorized", uncategorized);

        LambdaQueryWrapper<FileVaultCategory> qw = new LambdaQueryWrapper<>();
        qw.orderByAsc(FileVaultCategory::getSortOrder).orderByAsc(FileVaultCategory::getId);
        List<FileVaultCategory> all = categoryMapper.selectList(qw);

        Set<Long> sharedIds = new HashSet<>();
        if (StringUtils.hasText(actorUsername)) {
            List<Long> ids = categoryAclMapper.selectCategoryIdsByUsername(actorUsername.trim());
            if (ids != null) {
                sharedIds.addAll(ids);
            }
        }

        List<Map<String, Object>> myCreated = new ArrayList<>();
        List<Map<String, Object>> sharedWithMe = new ArrayList<>();

        for (FileVaultCategory c : all) {
            boolean isOwner = FileVaultCategoryPermission.isCategoryOwner(actorUsername, c);
            Map<String, Boolean> perms;
            if (actorIsManager) {
                perms = FileVaultCategoryPermission.managerPermissions(isOwner);
            } else {
                FileVaultCategoryAcl acl = resolveAcl(c.getId(), actorUsername);
                perms = FileVaultCategoryPermission.resolveCategoryPermissions(
                        actorUsername, false, c, acl);
                boolean legacyOpen = FileVaultCategoryPermission.isLegacyOpenCategory(c);
                boolean hasAcl = sharedIds.contains(c.getId());
                if (!isOwner && !legacyOpen && !hasAcl && !Boolean.TRUE.equals(perms.get("canAccess"))) {
                    continue;
                }
                if (!isOwner && legacyOpen) {
                    perms = FileVaultCategoryPermission.resolveCategoryPermissions(actorUsername, false, c, acl);
                }
            }

            Map<String, Object> tab = toCategoryTab(c, perms);
            if (isOwner) {
                myCreated.add(tab);
            } else if (actorIsManager || sharedIds.contains(c.getId())
                    || FileVaultCategoryPermission.isLegacyOpenCategory(c)
                    || Boolean.TRUE.equals(perms.get("canAccess"))) {
                sharedWithMe.add(tab);
            }
        }

        result.put("myCreated", myCreated);
        result.put("sharedWithMe", sharedWithMe);
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> createCategory(String name, String ownerUsername) {
        if (!StringUtils.hasText(ownerUsername)) {
            throw new IllegalArgumentException("未登录，无法创建目录");
        }
        String trimmed = requireCategoryName(name);
        LambdaQueryWrapper<FileVaultCategory> exists = new LambdaQueryWrapper<>();
        exists.eq(FileVaultCategory::getName, trimmed);
        if (categoryMapper.selectCount(exists) > 0) {
            throw new IllegalArgumentException("目录已存在：" + trimmed);
        }
        if (UNCATEGORIZED_NAME.equals(trimmed)) {
            throw new IllegalArgumentException("「未分类」为系统保留名称");
        }
        FileVaultCategory row = new FileVaultCategory();
        row.setName(trimmed);
        row.setOwnerUsername(ownerUsername.trim());
        row.setSortOrder(nextSortOrder());
        row.setCreatedAt(LocalDateTime.now());
        categoryMapper.insert(row);
        Map<String, Boolean> perms = FileVaultCategoryPermission.resolveCategoryPermissions(
                ownerUsername, false, row, null);
        return toCategoryTab(row, perms);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteCategory(long categoryId, String actorUsername, boolean actorIsManager) {
        if (categoryId <= 0) {
            throw new IllegalArgumentException("「未分类」不可删除");
        }
        FileVaultCategory cat = requireCategory(categoryId);
        FileVaultCategoryPermission.requireDeleteCategory(actorUsername, actorIsManager, cat);
        int itemCount = categoryMapper.countItemsByCategoryId(categoryId);
        int refCount = categoryMapper.countAllItemsByCategoryId(categoryId);
        if (refCount > 0) {
            LambdaUpdateWrapper<FileVaultItem> move = new LambdaUpdateWrapper<>();
            move.eq(FileVaultItem::getCategoryId, categoryId)
                    .set(FileVaultItem::getCategoryId, null)
                    .set(FileVaultItem::getUpdatedAt, LocalDateTime.now());
            itemMapper.update(null, move);
        }
        categoryAclMapper.deleteByCategoryId(categoryId);
        categoryMapper.deleteById(categoryId);
        log.info("文件库目录已删除 id={} name={} movedActiveItems={} movedAllRefs={}", categoryId, cat.getName(), itemCount, refCount);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> renameCategory(long categoryId, String newName, String actorUsername, boolean actorIsManager) {
        if (categoryId <= 0) {
            throw new IllegalArgumentException("「未分类」不可重命名");
        }
        FileVaultCategory cat = requireCategory(categoryId);
        FileVaultCategoryPermission.requireManageAcl(actorUsername, actorIsManager, cat);
        String trimmed = requireCategoryName(newName);
        if (UNCATEGORIZED_NAME.equals(trimmed)) {
            throw new IllegalArgumentException("「未分类」为系统保留名称");
        }
        if (!trimmed.equalsIgnoreCase(cat.getName())) {
            LambdaQueryWrapper<FileVaultCategory> exists = new LambdaQueryWrapper<>();
            exists.eq(FileVaultCategory::getName, trimmed).ne(FileVaultCategory::getId, categoryId);
            if (categoryMapper.selectCount(exists) > 0) {
                throw new IllegalArgumentException("目录已存在：" + trimmed);
            }
        }
        cat.setName(trimmed);
        categoryMapper.updateById(cat);
        Map<String, Boolean> perms = FileVaultCategoryPermission.resolveCategoryPermissions(
                actorUsername, actorIsManager, cat, resolveAcl(categoryId, actorUsername));
        return toCategoryTab(cat, perms);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void reorderCategories(List<Long> orderedCategoryIds, String actorUsername, boolean actorIsManager) {
        if (orderedCategoryIds == null || orderedCategoryIds.isEmpty()) {
            return;
        }
        int order = 0;
        for (Long categoryId : orderedCategoryIds) {
            if (categoryId == null || categoryId <= 0) {
                continue;
            }
            FileVaultCategory cat = requireCategory(categoryId);
            if (!actorIsManager && !FileVaultCategoryPermission.isCategoryOwner(actorUsername, cat)) {
                throw new IllegalArgumentException("仅目录创建者或超级管理员可调整排序：" + cat.getName());
            }
            FileVaultCategory row = new FileVaultCategory();
            row.setId(categoryId);
            row.setSortOrder(order++);
            categoryMapper.updateById(row);
        }
    }

    @Override
    public Map<String, Object> listItemsPage(Long categoryId, boolean uncategorizedOnly, String keyword,
                                              int pageNum, int pageSize,
                                              String actorUsername, boolean actorIsManager) {
        int pn = Math.max(1, pageNum);
        int ps = Math.min(500, Math.max(1, pageSize));
        int offset = (pn - 1) * ps;
        String kw = toLikeKeyword(keyword);

        FileVaultCategory cat = null;
        FileVaultCategoryAcl acl = null;
        int total;
        List<Map<String, Object>> raw;

        if (uncategorizedOnly) {
            total = itemMapper.countUncategorized(kw);
            raw = itemMapper.selectPageUncategorized(kw, offset, ps);
        } else if (categoryId != null && categoryId > 0) {
            cat = requireCategory(categoryId);
            acl = resolveAcl(categoryId, actorUsername);
            Map<String, Boolean> perms = FileVaultCategoryPermission.resolveCategoryPermissions(
                    actorUsername, actorIsManager, cat, acl);
            FileVaultCategoryPermission.requireAccess(perms);
            total = itemMapper.countByCategoryId(categoryId, kw);
            raw = itemMapper.selectPageByCategoryId(categoryId, kw, offset, ps);
        } else {
            throw new IllegalArgumentException("请指定目录");
        }

        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> row : raw) {
            list.add(toItemRow(row, actorUsername, actorIsManager, cat, acl));
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("list", list);
        result.put("total", total);
        result.put("pageNum", pn);
        result.put("pageSize", ps);
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> uploadNew(MultipartFile file, Long categoryId, String remark, String operator,
                                           String ownerUsername, boolean actorIsManager) throws Exception {
        if (!StringUtils.hasText(ownerUsername)) {
            throw new IllegalArgumentException("未登录，无法上传");
        }
        byte[] data = readFileBytes(file);
        String fileName = requireFileName(file.getOriginalFilename());
        if (categoryId != null && categoryId <= 0) {
            categoryId = null;
        }
        FileVaultCategory cat = null;
        FileVaultCategoryAcl acl = null;
        if (categoryId != null) {
            cat = requireCategory(categoryId);
            acl = resolveAcl(categoryId, ownerUsername);
            Map<String, Boolean> perms = FileVaultCategoryPermission.resolveCategoryPermissions(
                    ownerUsername, actorIsManager, cat, acl);
            FileVaultCategoryPermission.requireUpload(perms);
        }
        LocalDateTime now = LocalDateTime.now();
        FileVaultItem item = new FileVaultItem();
        item.setCategoryId(categoryId);
        item.setOwnerUsername(ownerUsername.trim());
        item.setRemark(trim(remark));
        item.setCurrentVersionNo(1);
        item.setCreatedAt(now);
        item.setUpdatedAt(now);
        itemMapper.insert(item);

        FileVaultVersion ver = buildVersion(item.getId(), 1, fileName, file.getContentType(), data, operator, remark, now);
        versionMapper.insert(ver);
        logOperation("UPLOAD", item.getId(), categoryId, ownerUsername, fileName, "v1");
        return requireItemRow(item.getId(), ownerUsername, actorIsManager);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> replaceContent(long itemId, MultipartFile file, String remark, String operator,
                                              String actorUsername, boolean actorIsManager) throws Exception {
        FileVaultItem item = requireActiveItem(itemId);
        requireItemReplace(item, actorUsername, actorIsManager);
        byte[] data = readFileBytes(file);
        String fileName = requireFileName(file.getOriginalFilename());
        int newVer = (item.getCurrentVersionNo() == null ? 0 : item.getCurrentVersionNo()) + 1;
        LocalDateTime now = LocalDateTime.now();
        String versionRemark = resolveVersionRemark(remark, item.getRemark());

        FileVaultVersion ver = buildVersion(itemId, newVer, fileName, file.getContentType(), data, operator,
                versionRemark, now);
        versionMapper.insert(ver);

        LambdaUpdateWrapper<FileVaultItem> uw = new LambdaUpdateWrapper<>();
        uw.eq(FileVaultItem::getId, itemId)
                .set(FileVaultItem::getCurrentVersionNo, newVer)
                .set(FileVaultItem::getRemark, versionRemark)
                .set(FileVaultItem::getUpdatedAt, now);
        itemMapper.update(null, uw);
        logOperation("REPLACE", itemId, item.getCategoryId(), actorUsername, fileName, "v" + newVer);
        return requireItemRow(itemId, actorUsername, actorIsManager);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> updateItemMeta(long itemId, Long categoryId, String remark,
                                              String actorUsername, boolean actorIsManager) {
        FileVaultItem item = requireActiveItem(itemId);
        requireItemClassify(item, actorUsername, actorIsManager);
        if (categoryId != null && categoryId <= 0) {
            categoryId = null;
        }
        if (categoryId != null) {
            FileVaultCategory target = requireCategory(categoryId);
            FileVaultCategoryAcl acl = resolveAcl(categoryId, actorUsername);
            Map<String, Boolean> perms = FileVaultCategoryPermission.resolveCategoryPermissions(
                    actorUsername, actorIsManager, target, acl);
            FileVaultCategoryPermission.requireUpload(perms);
        }
        String trimmedRemark = trim(remark);
        LambdaUpdateWrapper<FileVaultItem> uw = new LambdaUpdateWrapper<>();
        uw.eq(FileVaultItem::getId, itemId)
                .set(FileVaultItem::getCategoryId, categoryId)
                .set(FileVaultItem::getRemark, trimmedRemark)
                .set(FileVaultItem::getUpdatedAt, LocalDateTime.now());
        itemMapper.update(null, uw);
        syncCurrentVersionRemark(itemId, item.getCurrentVersionNo(), trimmedRemark);
        return requireItemRow(itemId, actorUsername, actorIsManager);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteItem(long itemId, String actorUsername, boolean actorIsManager) {
        FileVaultItem item = requireActiveItem(itemId);
        requireItemDelete(item, actorUsername, actorIsManager);
        String fileName = resolveItemFileName(itemId);
        LocalDateTime now = LocalDateTime.now();
        LambdaUpdateWrapper<FileVaultItem> uw = new LambdaUpdateWrapper<>();
        uw.eq(FileVaultItem::getId, itemId)
                .set(FileVaultItem::getDeletedAt, now)
                .set(FileVaultItem::getDeletedBy, actorUsername.trim())
                .set(FileVaultItem::getUpdatedAt, now);
        itemMapper.update(null, uw);
        logOperation("DELETE", itemId, item.getCategoryId(), actorUsername, fileName, "移入回收站");
    }

    @Override
    public Map<String, Object> listTrashPage(String keyword, int pageNum, int pageSize,
                                              String actorUsername, boolean actorIsManager) {
        int pn = Math.max(1, pageNum);
        int ps = Math.min(500, Math.max(1, pageSize));
        int offset = (pn - 1) * ps;
        String kw = toLikeKeyword(keyword);
        int total = itemMapper.countTrash(kw, actorUsername, actorIsManager);
        List<Map<String, Object>> raw = itemMapper.selectTrashPage(kw, offset, ps, actorUsername, actorIsManager);
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> row : raw) {
            list.add(toTrashItemRow(row, actorUsername, actorIsManager));
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("list", list);
        result.put("total", total);
        result.put("pageNum", pn);
        result.put("pageSize", ps);
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> restoreItem(long itemId, String actorUsername, boolean actorIsManager) {
        FileVaultItem item = requireTrashedItem(itemId);
        requireTrashManage(item, actorUsername, actorIsManager);
        String fileName = resolveItemFileName(itemId);
        LocalDateTime now = LocalDateTime.now();
        LambdaUpdateWrapper<FileVaultItem> uw = new LambdaUpdateWrapper<>();
        uw.eq(FileVaultItem::getId, itemId)
                .set(FileVaultItem::getDeletedAt, null)
                .set(FileVaultItem::getDeletedBy, null)
                .set(FileVaultItem::getUpdatedAt, now);
        itemMapper.update(null, uw);
        logOperation("RESTORE", itemId, item.getCategoryId(), actorUsername, fileName, "从回收站恢复");
        return requireItemRow(itemId, actorUsername, actorIsManager);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void purgeItem(long itemId, String actorUsername, boolean actorIsManager) {
        FileVaultItem item = requireTrashedItem(itemId);
        requireTrashManage(item, actorUsername, actorIsManager);
        String fileName = resolveItemFileName(itemId);
        Long categoryId = item.getCategoryId();
        LambdaQueryWrapper<FileVaultVersion> vq = new LambdaQueryWrapper<>();
        vq.eq(FileVaultVersion::getItemId, itemId);
        versionMapper.delete(vq);
        itemMapper.deleteById(itemId);
        logOperation("PURGE", itemId, categoryId, actorUsername, fileName, "彻底删除");
    }

    @Override
    public Map<String, Object> listOperationLogs(String keyword, int pageNum, int pageSize,
                                                  String actorUsername, boolean actorIsManager) {
        if (!actorIsManager) {
            throw new IllegalArgumentException("仅管理员可查看操作审计");
        }
        int pn = Math.max(1, pageNum);
        int ps = Math.min(200, Math.max(1, pageSize));
        int offset = (pn - 1) * ps;
        String kw = toLikeKeyword(keyword);
        int total = operationLogMapper.countPage(kw);
        List<Map<String, Object>> raw = operationLogMapper.selectPage(kw, offset, ps);
        List<Map<String, Object>> list = new ArrayList<>();
        for (Map<String, Object> row : raw) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", row.get("id"));
            m.put("itemId", row.get("item_id"));
            m.put("categoryId", row.get("category_id"));
            m.put("action", row.get("action"));
            m.put("actionLabel", actionLabel(String.valueOf(row.get("action"))));
            m.put("username", row.get("username"));
            m.put("fileName", row.get("file_name"));
            m.put("detail", row.get("detail"));
            m.put("createdAt", row.get("created_at"));
            list.add(m);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("list", list);
        result.put("total", total);
        result.put("pageNum", pn);
        result.put("pageSize", ps);
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> copyItem(long itemId, Long targetCategoryId, String remark,
                                        String operator, String actorUsername, boolean actorIsManager) {
        FileVaultItem source = requireActiveItem(itemId);
        requireItemCopy(source, actorUsername, actorIsManager);

        if (targetCategoryId == null || targetCategoryId <= 0) {
            throw new IllegalArgumentException("请选择目标目录");
        }
        FileVaultCategory target = requireCategory(targetCategoryId);
        FileVaultCategoryAcl targetAcl = resolveAcl(targetCategoryId, actorUsername);
        Map<String, Boolean> targetPerms = FileVaultCategoryPermission.resolveCategoryPermissions(
                actorUsername, actorIsManager, target, targetAcl);
        FileVaultCategoryPermission.requireUpload(targetPerms);

        int verNo = source.getCurrentVersionNo() == null ? 1 : source.getCurrentVersionNo();
        FileVaultVersion srcVer = versionMapper.selectWithFileData(itemId, verNo);
        if (srcVer == null || srcVer.getFileData() == null || srcVer.getFileData().length == 0) {
            throw new IllegalArgumentException("源文件版本不存在");
        }
        byte[] fileData = java.util.Arrays.copyOf(srcVer.getFileData(), srcVer.getFileData().length);

        LocalDateTime now = LocalDateTime.now();
        String copyRemark = StringUtils.hasText(remark) ? trim(remark) : trim(source.getRemark());
        String copyFileName = resolveCopyFileName(srcVer.getFileName());
        FileVaultItem newItem = new FileVaultItem();
        newItem.setCategoryId(targetCategoryId);
        newItem.setOwnerUsername(actorUsername.trim());
        newItem.setRemark(copyRemark);
        newItem.setCurrentVersionNo(1);
        newItem.setCreatedAt(now);
        newItem.setUpdatedAt(now);
        itemMapper.insert(newItem);

        FileVaultVersion ver = buildVersion(newItem.getId(), 1, copyFileName, srcVer.getContentType(),
                fileData, operator, copyRemark, now);
        versionMapper.insert(ver);
        return requireItemRow(newItem.getId(), actorUsername, actorIsManager);
    }

    @Override
    public List<Map<String, Object>> listVersions(long itemId, String actorUsername, boolean actorIsManager) {
        FileVaultItem item = requireActiveItem(itemId);
        requireItemDownload(item, actorUsername, actorIsManager);
        List<Map<String, Object>> list = versionMapper.selectMetaListByItemId(itemId);
        List<Map<String, Object>> out = new ArrayList<>();
        Integer currentVer = item.getCurrentVersionNo();
        for (Map<String, Object> v : list) {
            Map<String, Object> m = new LinkedHashMap<>();
            Object versionNo = v.get("version_no");
            m.put("versionNo", versionNo);
            m.put("fileName", v.get("file_name"));
            m.put("fileSize", v.get("file_size"));
            m.put("contentType", v.get("content_type"));
            m.put("operator", v.get("operator"));
            Object uploadNote = v.get("upload_note");
            String r = uploadNote == null ? null : String.valueOf(uploadNote).trim();
            if (!StringUtils.hasText(r) && currentVer != null && versionNo != null
                    && currentVer.intValue() == ((Number) versionNo).intValue()) {
                r = trim(item.getRemark());
            }
            m.put("remark", r);
            m.put("createdAt", v.get("created_at"));
            m.put("isCurrent", currentVer != null && versionNo != null
                    && currentVer.intValue() == ((Number) versionNo).intValue());
            out.add(m);
        }
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public Map<String, Object> rollbackToVersion(long itemId, int versionNo, String actorUsername, boolean actorIsManager) {
        if (versionNo <= 0) {
            throw new IllegalArgumentException("版本号无效");
        }
        FileVaultItem item = requireActiveItem(itemId);
        requireItemReplace(item, actorUsername, actorIsManager);
        FileVaultVersion target = versionMapper.selectWithFileData(itemId, versionNo);
        if (target == null || target.getFileData() == null || target.getFileData().length == 0) {
            throw new IllegalArgumentException("版本不存在：v" + versionNo);
        }
        int current = item.getCurrentVersionNo() == null ? 0 : item.getCurrentVersionNo();
        if (versionNo == current) {
            return requireItemRow(itemId, actorUsername, actorIsManager);
        }
        int newVer = current + 1;
        LocalDateTime now = LocalDateTime.now();
        String baseRemark = trim(target.getUploadNote());
        if (!StringUtils.hasText(baseRemark)) {
            baseRemark = trim(item.getRemark());
        }
        String rollbackNote = StringUtils.hasText(baseRemark)
                ? baseRemark + "（回滚自 v" + versionNo + "）"
                : "回滚自 v" + versionNo;

        FileVaultVersion ver = buildVersion(itemId, newVer, target.getFileName(), target.getContentType(),
                target.getFileData(), actorUsername, rollbackNote, now);
        versionMapper.insert(ver);

        LambdaUpdateWrapper<FileVaultItem> uw = new LambdaUpdateWrapper<>();
        uw.eq(FileVaultItem::getId, itemId)
                .set(FileVaultItem::getCurrentVersionNo, newVer)
                .set(FileVaultItem::getRemark, rollbackNote)
                .set(FileVaultItem::getUpdatedAt, now);
        itemMapper.update(null, uw);
        logOperation("ROLLBACK", itemId, item.getCategoryId(), actorUsername, target.getFileName(),
                "基于 v" + versionNo + " 新建 v" + newVer);
        log.info("文件库版本回滚 itemId={} 基于 v{} 新建 v{}（原最新 v{} 保留在历史）", itemId, versionNo, newVer, current);
        return requireItemRow(itemId, actorUsername, actorIsManager);
    }

    @Override
    public FileVaultDownload getDownload(long itemId, Integer versionNo,
                                         String actorUsername, boolean actorIsManager) {
        FileVaultItem item = requireActiveItem(itemId);
        requireItemDownload(item, actorUsername, actorIsManager);
        int ver = (versionNo == null || versionNo <= 0) ? item.getCurrentVersionNo() : versionNo;
        FileVaultVersion row = versionMapper.selectWithFileData(itemId, ver);
        if (row == null || row.getFileData() == null || row.getFileData().length == 0) {
            throw new IllegalArgumentException("版本不存在：v" + ver);
        }
        return new FileVaultDownload(row.getFileName(), row.getFileData());
    }

    @Override
    public List<Map<String, Object>> getCategoryAcl(long categoryId, String actorUsername, boolean actorIsManager) {
        FileVaultCategory cat = requireCategory(categoryId);
        FileVaultCategoryPermission.requireManageAcl(actorUsername, actorIsManager, cat);
        List<FileVaultCategoryAcl> rows = categoryAclMapper.selectByCategoryId(categoryId);
        List<Map<String, Object>> out = new ArrayList<>();
        for (FileVaultCategoryAcl acl : rows) {
            out.add(toAclRow(acl));
        }
        return out;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveCategoryAcl(long categoryId, List<Map<String, Object>> entries,
                                String actorUsername, boolean actorIsManager) {
        FileVaultCategory cat = requireCategory(categoryId);
        FileVaultCategoryPermission.requireManageAcl(actorUsername, actorIsManager, cat);
        categoryAclMapper.deleteByCategoryId(categoryId);
        if (entries == null || entries.isEmpty()) {
            return;
        }
        String owner = cat.getOwnerUsername();
        LocalDateTime now = LocalDateTime.now();
        Set<String> seen = new HashSet<>();
        for (Map<String, Object> e : entries) {
            String username = e.get("username") == null ? null : String.valueOf(e.get("username")).trim();
            if (!StringUtils.hasText(username)) {
                continue;
            }
            if (fileVaultAuthService.isHiddenFromAclPicker(username)) {
                continue;
            }
            if (StringUtils.hasText(owner) && owner.trim().equalsIgnoreCase(username)) {
                continue;
            }
            if (!seen.add(username.toLowerCase(Locale.ROOT))) {
                continue;
            }
            FileVaultUser user = userMapper.selectByUsername(username);
            if (user == null || !Boolean.TRUE.equals(user.getEnabled())) {
                throw new IllegalArgumentException("用户不存在或已禁用：" + username);
            }
            FileVaultCategoryAcl acl = new FileVaultCategoryAcl();
            acl.setCategoryId(categoryId);
            acl.setUsername(username);
            acl.setCanUpload(toBool(e.get("canUpload")));
            acl.setCanDownload(toBool(e.get("canDownload"), true));
            acl.setCanMove(toBool(e.get("canMove")));
            acl.setCanReplace(toBool(e.get("canReplace")));
            acl.setCanDelete(toBool(e.get("canDelete")));
            acl.setCanCopy(toBool(e.get("canCopy")));
            acl.setCreatedAt(now);
            categoryAclMapper.insert(acl);
        }
    }

    @Override
    public List<Map<String, Object>> listUserOptions() {
        LambdaQueryWrapper<FileVaultUser> qw = new LambdaQueryWrapper<>();
        qw.eq(FileVaultUser::getEnabled, true).orderByAsc(FileVaultUser::getUsername);
        List<FileVaultUser> users = userMapper.selectList(qw);
        List<Map<String, Object>> out = new ArrayList<>();
        for (FileVaultUser u : users) {
            if (fileVaultAuthService.isHiddenFromAclPicker(u.getUsername())) {
                continue;
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("username", u.getUsername());
            out.add(m);
        }
        return out;
    }

    private Map<String, Object> toCategoryTab(FileVaultCategory c, Map<String, Boolean> perms) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", c.getId());
        m.put("name", c.getName());
        m.put("builtin", false);
        m.put("sortOrder", c.getSortOrder());
        m.put("itemCount", categoryMapper.countItemsByCategoryId(c.getId()));
        m.put("createdAt", c.getCreatedAt());
        m.put("ownerUsername", c.getOwnerUsername());
        m.put("permissions", perms);
        return m;
    }

    private Map<String, Object> toAclRow(FileVaultCategoryAcl acl) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("username", acl.getUsername());
        m.put("canUpload", bool(acl.getCanUpload()));
        m.put("canDownload", bool(acl.getCanDownload()));
        m.put("canMove", bool(acl.getCanMove()));
        m.put("canReplace", bool(acl.getCanReplace()));
        m.put("canDelete", bool(acl.getCanDelete()));
        m.put("canCopy", bool(acl.getCanCopy()));
        return m;
    }

    private FileVaultCategoryAcl resolveAcl(long categoryId, String actorUsername) {
        if (!StringUtils.hasText(actorUsername)) {
            return null;
        }
        return categoryAclMapper.selectByCategoryAndUser(categoryId, actorUsername.trim());
    }

    private Map<String, Boolean> resolveItemPerms(FileVaultItem item, String actorUsername, boolean actorIsManager) {
        if (item.getCategoryId() == null || item.getCategoryId() <= 0) {
            return FileVaultCategoryPermission.uncategorizedPermissions(actorUsername, actorIsManager, item);
        }
        FileVaultCategory cat = categoryMapper.selectById(item.getCategoryId());
        FileVaultCategoryAcl acl = resolveAcl(item.getCategoryId(), actorUsername);
        return FileVaultCategoryPermission.itemPermissionsInCategory(actorUsername, actorIsManager, cat, acl, item);
    }

    private void requireItemClassify(FileVaultItem item, String actorUsername, boolean actorIsManager) {
        Map<String, Boolean> perms = resolveItemPerms(item, actorUsername, actorIsManager);
        FileVaultCategoryPermission.requireClassify(perms);
    }

    private void requireItemReplace(FileVaultItem item, String actorUsername, boolean actorIsManager) {
        Map<String, Boolean> perms = resolveItemPerms(item, actorUsername, actorIsManager);
        FileVaultCategoryPermission.requireReplace(perms);
    }

    private void requireItemDelete(FileVaultItem item, String actorUsername, boolean actorIsManager) {
        Map<String, Boolean> perms = resolveItemPerms(item, actorUsername, actorIsManager);
        FileVaultCategoryPermission.requireDelete(perms);
    }

    private void requireItemCopy(FileVaultItem item, String actorUsername, boolean actorIsManager) {
        Map<String, Boolean> perms = resolveItemPerms(item, actorUsername, actorIsManager);
        FileVaultCategoryPermission.requireCopy(perms);
    }

    private void requireItemDownload(FileVaultItem item, String actorUsername, boolean actorIsManager) {
        Map<String, Boolean> perms = resolveItemPerms(item, actorUsername, actorIsManager);
        FileVaultCategoryPermission.requireDownload(perms);
    }

    private Map<String, Object> requireItemRow(long itemId, String actorUsername, boolean actorIsManager) {
        Map<String, Object> row = itemMapper.selectOneWithCurrentVersion(itemId);
        if (row == null || row.isEmpty()) {
            throw new IllegalArgumentException("记录不存在");
        }
        FileVaultCategory cat = null;
        FileVaultCategoryAcl acl = null;
        Object catId = row.get("category_id");
        if (catId != null && ((Number) catId).longValue() > 0) {
            long cid = ((Number) catId).longValue();
            cat = categoryMapper.selectById(cid);
            acl = resolveAcl(cid, actorUsername);
        }
        return toItemRow(row, actorUsername, actorIsManager, cat, acl);
    }

    private Map<String, Object> toItemRow(Map<String, Object> row, String actorUsername, boolean actorIsManager,
                                            FileVaultCategory cat, FileVaultCategoryAcl acl) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", row.get("item_id"));
        Object catId = row.get("category_id");
        m.put("categoryId", catId);
        String catName = row.get("category_name") != null ? String.valueOf(row.get("category_name")) : UNCATEGORIZED_NAME;
        m.put("categoryName", StringUtils.hasText(catName) ? catName : UNCATEGORIZED_NAME);
        m.put("remark", row.get("item_remark"));
        Object owner = row.get("owner_username");
        String ownerStr = owner == null ? null : String.valueOf(owner);
        if (!StringUtils.hasText(ownerStr) && row.get("operator") != null) {
            ownerStr = String.valueOf(row.get("operator"));
        }
        m.put("ownerUsername", StringUtils.hasText(ownerStr) ? ownerStr.trim() : null);
        String operator = row.get("operator") == null ? null : String.valueOf(row.get("operator"));
        m.put("operator", StringUtils.hasText(operator) ? operator.trim() : null);
        m.put("versionNo", row.get("version_no"));
        m.put("versionCount", row.get("version_count"));
        m.put("fileName", row.get("file_name"));
        m.put("fileSize", row.get("file_size"));
        m.put("contentType", row.get("content_type"));
        m.put("firstUploadedAt", row.get("item_created_at"));
        m.put("lastUploadedAt", row.get("version_created_at"));
        m.put("itemUpdatedAt", row.get("item_updated_at"));

        FileVaultItem itemStub = new FileVaultItem();
        if (row.get("item_id") != null) {
            itemStub.setId(((Number) row.get("item_id")).longValue());
        }
        if (catId != null) {
            itemStub.setCategoryId(((Number) catId).longValue());
        }
        itemStub.setOwnerUsername(m.get("ownerUsername") == null ? null : String.valueOf(m.get("ownerUsername")));

        Map<String, Boolean> perms;
        if (catId == null || ((Number) catId).longValue() <= 0) {
            perms = FileVaultCategoryPermission.uncategorizedPermissions(actorUsername, actorIsManager, itemStub);
        } else if (cat != null) {
            perms = FileVaultCategoryPermission.itemPermissionsInCategory(actorUsername, actorIsManager, cat, acl, itemStub);
        } else {
            perms = FileVaultCategoryPermission.emptyPermissions();
        }
        m.put("permissions", perms);
        applyItemPermissionFlags(m, perms);
        return m;
    }

    private void applyItemPermissionFlags(Map<String, Object> m, Map<String, Boolean> perms) {
        boolean canMove = Boolean.TRUE.equals(perms.get("canMove"));
        boolean canReplace = Boolean.TRUE.equals(perms.get("canReplace"));
        boolean canDelete = Boolean.TRUE.equals(perms.get("canDelete"));
        boolean canCopy = Boolean.TRUE.equals(perms.get("canCopy"));
        m.put("canMove", canMove);
        m.put("canReplace", canReplace);
        m.put("canManage", canMove || canReplace || canDelete || canCopy);
        m.put("canDownload", Boolean.TRUE.equals(perms.get("canDownload")));
        m.put("canCopy", Boolean.TRUE.equals(perms.get("canCopy")));
        m.put("canDelete", Boolean.TRUE.equals(perms.get("canDelete")));
        m.put("canUpload", Boolean.TRUE.equals(perms.get("canUpload")));
    }

    private String resolveCopyFileName(String fileName) {
        if (!StringUtils.hasText(fileName)) {
            return "副本";
        }
        String trimmed = fileName.trim();
        int dot = trimmed.lastIndexOf('.');
        if (dot > 0) {
            return trimmed.substring(0, dot) + "_副本" + trimmed.substring(dot);
        }
        return trimmed + "_副本";
    }

    private FileVaultCategory requireCategory(long categoryId) {
        FileVaultCategory cat = categoryMapper.selectById(categoryId);
        if (cat == null) {
            throw new IllegalArgumentException("目录不存在");
        }
        return cat;
    }

    private FileVaultItem requireItem(long itemId) {
        FileVaultItem item = itemMapper.selectById(itemId);
        if (item == null) {
            throw new IllegalArgumentException("记录不存在");
        }
        return item;
    }

    private FileVaultItem requireActiveItem(long itemId) {
        FileVaultItem item = requireItem(itemId);
        if (item.getDeletedAt() != null) {
            throw new IllegalArgumentException("文件已在回收站中");
        }
        return item;
    }

    private FileVaultItem requireTrashedItem(long itemId) {
        FileVaultItem item = requireItem(itemId);
        if (item.getDeletedAt() == null) {
            throw new IllegalArgumentException("文件不在回收站中");
        }
        return item;
    }

    private void requireTrashManage(FileVaultItem item, String actorUsername, boolean actorIsManager) {
        if (actorIsManager) {
            return;
        }
        if (StringUtils.hasText(item.getDeletedBy())
                && item.getDeletedBy().trim().equalsIgnoreCase(actorUsername.trim())) {
            return;
        }
        if (StringUtils.hasText(item.getOwnerUsername())
                && item.getOwnerUsername().trim().equalsIgnoreCase(actorUsername.trim())) {
            return;
        }
        Map<String, Boolean> perms = resolveItemPerms(item, actorUsername, false);
        if (Boolean.TRUE.equals(perms.get("canDelete"))) {
            return;
        }
        throw new IllegalArgumentException("无权操作回收站中的此文件");
    }

    private void logOperation(String action, Long itemId, Long categoryId, String username,
                              String fileName, String detail) {
        FileVaultOperationLog row = new FileVaultOperationLog();
        row.setItemId(itemId);
        row.setCategoryId(categoryId);
        row.setAction(action);
        row.setUsername(StringUtils.hasText(username) ? username.trim() : "—");
        row.setFileName(trim(fileName));
        row.setDetail(trim(detail));
        row.setCreatedAt(LocalDateTime.now());
        operationLogMapper.insert(row);
    }

    private String resolveItemFileName(long itemId) {
        Map<String, Object> row = itemMapper.selectOneWithCurrentVersion(itemId);
        if (row == null || row.get("file_name") == null) {
            return null;
        }
        return String.valueOf(row.get("file_name"));
    }

    private Map<String, Object> toTrashItemRow(Map<String, Object> row, String actorUsername, boolean actorIsManager) {
        Map<String, Object> m = toItemRow(row, actorUsername, actorIsManager, null, null);
        m.put("deletedAt", row.get("deleted_at"));
        m.put("deletedBy", row.get("deleted_by"));
        m.put("inTrash", true);
        FileVaultItem item = requireItem(((Number) row.get("item_id")).longValue());
        boolean canManage = actorIsManager;
        if (!canManage) {
            try {
                requireTrashManage(item, actorUsername, false);
                canManage = true;
            } catch (IllegalArgumentException ignored) {
                canManage = false;
            }
        }
        m.put("canRestore", canManage);
        m.put("canPurge", canManage);
        return m;
    }

    private static String actionLabel(String action) {
        if (action == null) {
            return "—";
        }
        switch (action) {
            case "UPLOAD":
                return "上传";
            case "REPLACE":
                return "覆盖";
            case "DELETE":
                return "删除";
            case "ROLLBACK":
                return "回滚";
            case "RESTORE":
                return "恢复";
            case "PURGE":
                return "彻底删除";
            default:
                return action;
        }
    }

    private FileVaultVersion buildVersion(long itemId, int versionNo, String fileName, String contentType,
                                          byte[] data, String operator, String uploadNote, LocalDateTime createdAt) {
        FileVaultVersion ver = new FileVaultVersion();
        ver.setItemId(itemId);
        ver.setVersionNo(versionNo);
        ver.setFileName(fileName.trim());
        ver.setContentType(resolveContentType(fileName, contentType));
        ver.setFileData(data);
        ver.setFileSize((long) data.length);
        ver.setOperator(trim(operator));
        ver.setUploadNote(trim(uploadNote));
        ver.setCreatedAt(createdAt);
        return ver;
    }

    private byte[] readFileBytes(MultipartFile file) throws Exception {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("文件不能为空");
        }
        return file.getBytes();
    }

    private String requireFileName(String fileName) {
        if (!StringUtils.hasText(fileName)) {
            throw new IllegalArgumentException("文件名不能为空");
        }
        return fileName.trim();
    }

    private String requireCategoryName(String name) {
        if (!StringUtils.hasText(name)) {
            throw new IllegalArgumentException("目录名称不能为空");
        }
        String trimmed = name.trim();
        if (trimmed.length() > 80) {
            throw new IllegalArgumentException("目录名称不能超过80字");
        }
        return trimmed;
    }

    private int nextSortOrder() {
        LambdaQueryWrapper<FileVaultCategory> qw = new LambdaQueryWrapper<>();
        qw.orderByDesc(FileVaultCategory::getSortOrder).last("OFFSET 0 ROWS FETCH NEXT 1 ROWS ONLY");
        FileVaultCategory last = categoryMapper.selectOne(qw);
        return last == null || last.getSortOrder() == null ? 0 : last.getSortOrder() + 1;
    }

    private String trim(String s) {
        return s == null ? null : s.trim();
    }

    private String toLikeKeyword(String keyword) {
        if (!StringUtils.hasText(keyword)) {
            return null;
        }
        return "%" + keyword.trim().replace("%", "").replace("_", "") + "%";
    }

    private String resolveVersionRemark(String remark, String fallbackRemark) {
        if (remark != null) {
            return trim(remark);
        }
        return trim(fallbackRemark);
    }

    private void syncCurrentVersionRemark(long itemId, Integer versionNo, String remark) {
        if (versionNo == null || versionNo <= 0) {
            return;
        }
        LambdaUpdateWrapper<FileVaultVersion> vuw = new LambdaUpdateWrapper<>();
        vuw.eq(FileVaultVersion::getItemId, itemId)
                .eq(FileVaultVersion::getVersionNo, versionNo)
                .set(FileVaultVersion::getUploadNote, remark);
        versionMapper.update(null, vuw);
    }

    private String resolveContentType(String fileName, String contentType) {
        if (StringUtils.hasText(contentType)) {
            return contentType;
        }
        return "application/octet-stream";
    }

    private boolean toBool(Object v) {
        return toBool(v, false);
    }

    private boolean toBool(Object v, boolean defaultVal) {
        if (v == null) {
            return defaultVal;
        }
        if (v instanceof Boolean) {
            return (Boolean) v;
        }
        return Boolean.parseBoolean(String.valueOf(v));
    }

    private boolean bool(Boolean v) {
        return Boolean.TRUE.equals(v);
    }
}
