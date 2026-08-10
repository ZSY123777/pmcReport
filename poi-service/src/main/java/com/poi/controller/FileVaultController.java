package com.poi.controller;

import com.poi.common.Result;
import com.poi.service.FileVaultAuthService;
import com.poi.service.FileVaultService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * 文件库（专用表 file_vault_*）
 * Base: /poi-api/file-vault
 */
@Slf4j
@RestController
@RequestMapping("/file-vault")
public class FileVaultController {

    @Autowired
    private FileVaultService fileVaultService;

    @Autowired
    private FileVaultAuthService fileVaultAuthService;

    @GetMapping("/categories")
    public Result<Map<String, Object>> categories(HttpServletRequest request) {
        try {
            Actor actor = resolveActor(request);
            return Result.success("查询成功", fileVaultService.listCategoryTabs(actor.username, actor.isManager));
        } catch (Exception e) {
            log.error("文件库目录列表失败", e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/categories")
    public Result<Map<String, Object>> createCategory(HttpServletRequest request,
                                                      @RequestParam("name") String name) {
        try {
            Actor actor = resolveActor(request);
            return Result.success("创建成功", fileVaultService.createCategory(name, actor.username));
        } catch (Exception e) {
            log.error("文件库创建目录失败 name={}", name, e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/categories/{categoryId}/delete")
    public Result<Void> deleteCategory(HttpServletRequest request,
                                       @PathVariable("categoryId") long categoryId) {
        try {
            Actor actor = resolveActor(request);
            fileVaultService.deleteCategory(categoryId, actor.username, actor.isManager);
            return Result.success("目录已删除", null);
        } catch (Exception e) {
            log.error("文件库删除目录失败 categoryId={}", categoryId, e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/categories/{categoryId}/rename")
    public Result<Map<String, Object>> renameCategory(HttpServletRequest request,
                                                        @PathVariable("categoryId") long categoryId,
                                                        @RequestParam("name") String name) {
        try {
            Actor actor = resolveActor(request);
            return Result.success("重命名成功",
                    fileVaultService.renameCategory(categoryId, name, actor.username, actor.isManager));
        } catch (Exception e) {
            log.error("文件库重命名目录失败 categoryId={}", categoryId, e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/categories/reorder")
    public Result<Void> reorderCategories(HttpServletRequest request,
                                          @RequestBody List<Long> orderedCategoryIds) {
        try {
            Actor actor = resolveActor(request);
            fileVaultService.reorderCategories(orderedCategoryIds, actor.username, actor.isManager);
            return Result.success("排序已保存", null);
        } catch (Exception e) {
            log.error("文件库目录排序失败", e);
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/categories/{categoryId}/acl")
    public Result<List<Map<String, Object>>> getCategoryAcl(HttpServletRequest request,
                                                             @PathVariable("categoryId") long categoryId) {
        try {
            Actor actor = resolveActor(request);
            return Result.success("查询成功",
                    fileVaultService.getCategoryAcl(categoryId, actor.username, actor.isManager));
        } catch (Exception e) {
            log.error("文件库目录授权查询失败 categoryId={}", categoryId, e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/categories/{categoryId}/acl")
    public Result<Void> saveCategoryAcl(HttpServletRequest request,
                                        @PathVariable("categoryId") long categoryId,
                                        @RequestBody List<Map<String, Object>> entries) {
        try {
            Actor actor = resolveActor(request);
            fileVaultService.saveCategoryAcl(categoryId, entries, actor.username, actor.isManager);
            return Result.success("授权已保存", null);
        } catch (Exception e) {
            log.error("文件库目录授权保存失败 categoryId={}", categoryId, e);
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/users")
    public Result<List<Map<String, Object>>> listUsers() {
        try {
            return Result.success("查询成功", fileVaultService.listUserOptions());
        } catch (Exception e) {
            log.error("文件库用户选项失败", e);
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/items")
    public Result<Map<String, Object>> listItems(
            HttpServletRequest request,
            @RequestParam(value = "categoryId", required = false) Long categoryId,
            @RequestParam(value = "uncategorized", required = false, defaultValue = "false") boolean uncategorized,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "pageNum", required = false, defaultValue = "1") int pageNum,
            @RequestParam(value = "pageSize", required = false, defaultValue = "50") int pageSize) {
        try {
            Actor actor = resolveActor(request);
            return Result.success("查询成功",
                    fileVaultService.listItemsPage(categoryId, uncategorized, keyword, pageNum, pageSize,
                            actor.username, actor.isManager));
        } catch (Exception e) {
            log.error("文件库列表失败", e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/items")
    public Result<Map<String, Object>> upload(
            HttpServletRequest request,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "categoryId", required = false) Long categoryId,
            @RequestParam(value = "remark", required = false) String remark,
            @RequestParam(value = "operator", required = false) String operator) {
        try {
            Actor actor = resolveActor(request);
            String op = StringUtils.hasText(operator) ? operator.trim() : actor.username;
            Map<String, Object> meta = fileVaultService.uploadNew(
                    file, categoryId, remark, op, actor.username, actor.isManager);
            return Result.success("上传成功", meta);
        } catch (Exception e) {
            log.error("文件库上传失败", e);
            return Result.error(e.getMessage());
        }
    }

    @PutMapping("/items/{itemId}/content")
    public Result<Map<String, Object>> replace(
            HttpServletRequest request,
            @PathVariable("itemId") long itemId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "remark", required = false) String remark,
            @RequestParam(value = "operator", required = false) String operator) {
        try {
            Actor actor = resolveActor(request);
            String op = StringUtils.hasText(operator) ? operator.trim() : actor.username;
            Map<String, Object> meta = fileVaultService.replaceContent(
                    itemId, file, remark, op, actor.username, actor.isManager);
            return Result.success("覆盖成功", meta);
        } catch (Exception e) {
            log.error("文件库覆盖失败 itemId={}", itemId, e);
            return Result.error(e.getMessage());
        }
    }

    @PatchMapping("/items/{itemId}")
    public Result<Map<String, Object>> patchMeta(
            HttpServletRequest request,
            @PathVariable("itemId") long itemId,
            @RequestParam(value = "categoryId", required = false) Long categoryId,
            @RequestParam(value = "uncategorized", required = false, defaultValue = "false") boolean uncategorized,
            @RequestParam(value = "remark", required = false) String remark) {
        return updateItemMetaInternal(request, itemId, categoryId, uncategorized, remark);
    }

    @PostMapping("/items/{itemId}/meta")
    public Result<Map<String, Object>> updateMetaPost(
            HttpServletRequest request,
            @PathVariable("itemId") long itemId,
            @RequestParam(value = "categoryId", required = false) Long categoryId,
            @RequestParam(value = "uncategorized", required = false, defaultValue = "false") boolean uncategorized,
            @RequestParam(value = "remark", required = false) String remark) {
        return updateItemMetaInternal(request, itemId, categoryId, uncategorized, remark);
    }

    @PostMapping("/items/{itemId}/copy")
    public Result<Map<String, Object>> copyItem(
            HttpServletRequest request,
            @PathVariable("itemId") long itemId,
            @RequestParam("targetCategoryId") Long targetCategoryId,
            @RequestParam(value = "remark", required = false) String remark,
            @RequestParam(value = "operator", required = false) String operator) {
        try {
            Actor actor = resolveActor(request);
            String op = StringUtils.hasText(operator) ? operator.trim() : actor.username;
            Map<String, Object> meta = fileVaultService.copyItem(
                    itemId, targetCategoryId, remark, op, actor.username, actor.isManager);
            return Result.success("复制成功", meta);
        } catch (Exception e) {
            log.error("文件库复制失败 itemId={}", itemId, e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/items/{itemId}/delete")
    public Result<Void> deleteItem(HttpServletRequest request, @PathVariable("itemId") long itemId) {
        try {
            Actor actor = resolveActor(request);
            fileVaultService.deleteItem(itemId, actor.username, actor.isManager);
            return Result.success("已移入回收站", null);
        } catch (Exception e) {
            log.error("文件库删除失败 itemId={}", itemId, e);
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/trash")
    public Result<Map<String, Object>> listTrash(
            HttpServletRequest request,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "pageNum", required = false, defaultValue = "1") int pageNum,
            @RequestParam(value = "pageSize", required = false, defaultValue = "50") int pageSize) {
        try {
            Actor actor = resolveActor(request);
            return Result.success("查询成功",
                    fileVaultService.listTrashPage(keyword, pageNum, pageSize, actor.username, actor.isManager));
        } catch (Exception e) {
            log.error("文件库回收站列表失败", e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/trash/{itemId}/restore")
    public Result<Map<String, Object>> restoreTrashItem(HttpServletRequest request,
                                                          @PathVariable("itemId") long itemId) {
        try {
            Actor actor = resolveActor(request);
            return Result.success("已恢复",
                    fileVaultService.restoreItem(itemId, actor.username, actor.isManager));
        } catch (Exception e) {
            log.error("文件库恢复失败 itemId={}", itemId, e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/trash/{itemId}/purge")
    public Result<Void> purgeTrashItem(HttpServletRequest request, @PathVariable("itemId") long itemId) {
        try {
            Actor actor = resolveActor(request);
            fileVaultService.purgeItem(itemId, actor.username, actor.isManager);
            return Result.success("已彻底删除", null);
        } catch (Exception e) {
            log.error("文件库彻底删除失败 itemId={}", itemId, e);
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/audit-logs")
    public Result<Map<String, Object>> auditLogs(
            HttpServletRequest request,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "pageNum", required = false, defaultValue = "1") int pageNum,
            @RequestParam(value = "pageSize", required = false, defaultValue = "50") int pageSize) {
        try {
            Actor actor = resolveActor(request);
            return Result.success("查询成功",
                    fileVaultService.listOperationLogs(keyword, pageNum, pageSize, actor.username, actor.isManager));
        } catch (Exception e) {
            log.error("文件库审计日志失败", e);
            return Result.error(e.getMessage());
        }
    }

    private Result<Map<String, Object>> updateItemMetaInternal(
            HttpServletRequest request, long itemId, Long categoryId, boolean uncategorized, String remark) {
        try {
            Actor actor = resolveActor(request);
            Long cat = uncategorized ? 0L : categoryId;
            Map<String, Object> meta = fileVaultService.updateItemMeta(
                    itemId, cat, remark, actor.username, actor.isManager);
            return Result.success("已保存", meta);
        } catch (Exception e) {
            log.error("文件库更新归类失败 itemId={}", itemId, e);
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/items/{itemId}/versions")
    public Result<List<Map<String, Object>>> versions(HttpServletRequest request,
                                                      @PathVariable("itemId") long itemId) {
        try {
            Actor actor = resolveActor(request);
            return Result.success("查询成功",
                    fileVaultService.listVersions(itemId, actor.username, actor.isManager));
        } catch (Exception e) {
            log.error("文件库版本列表失败 itemId={}", itemId, e);
            return Result.error(e.getMessage());
        }
    }

    @PostMapping("/items/{itemId}/versions/{versionNo}/rollback")
    public Result<Map<String, Object>> rollbackVersion(
            HttpServletRequest request,
            @PathVariable("itemId") long itemId,
            @PathVariable("versionNo") int versionNo) {
        try {
            Actor actor = resolveActor(request);
            return Result.success("已回滚至 v" + versionNo,
                    fileVaultService.rollbackToVersion(itemId, versionNo, actor.username, actor.isManager));
        } catch (Exception e) {
            log.error("文件库版本回滚失败 itemId={} versionNo={}", itemId, versionNo, e);
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/items/{itemId}/download")
    public void download(
            HttpServletRequest request,
            @PathVariable("itemId") long itemId,
            @RequestParam(value = "versionNo", required = false) Integer versionNo,
            HttpServletResponse response) {
        try {
            Actor actor = resolveActor(request);
            FileVaultService.FileVaultDownload doc = fileVaultService.getDownload(
                    itemId, versionNo, actor.username, actor.isManager);
            String fileName = doc.getFileName();
            String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replaceAll("\\+", "%20");
            String asciiFallback = fileName.replaceAll("[^\\x00-\\x7F]", "_");
            if (!StringUtils.hasText(asciiFallback)) {
                asciiFallback = "download.bin";
            }
            response.setContentType("application/octet-stream");
            response.setHeader("Content-Disposition",
                    String.format("attachment; filename=\"%s\"; filename*=UTF-8''%s", asciiFallback, encoded));
            response.setContentLength(doc.getData().length);
            response.getOutputStream().write(doc.getData());
            response.getOutputStream().flush();
        } catch (Exception e) {
            log.error("文件库下载失败 itemId={}", itemId, e);
            writeError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, e.getMessage());
        }
    }

    private Actor resolveActor(HttpServletRequest request) {
        String username = request == null ? null : (String) request.getAttribute("fileVaultUsername");
        if (!StringUtils.hasText(username)) {
            throw new IllegalArgumentException("未登录");
        }
        String name = username.trim();
        return new Actor(name, fileVaultAuthService.isManager(name));
    }

    private static final class Actor {
        final String username;
        final boolean isManager;

        Actor(String username, boolean isManager) {
            this.username = username;
            this.isManager = isManager;
        }
    }

    private void writeError(HttpServletResponse response, int status, String message) {
        try {
            response.setStatus(status);
            response.setContentType("application/json;charset=UTF-8");
            String msg = message == null ? "error" : message.replace("\"", "\\\"");
            response.getWriter().write("{\"code\":" + status + ",\"message\":\"" + msg + "\"}");
        } catch (IOException ignored) {
        }
    }
}
