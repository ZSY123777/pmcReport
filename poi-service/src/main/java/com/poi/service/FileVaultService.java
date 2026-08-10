package com.poi.service;

import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

public interface FileVaultService {

    String UNCATEGORIZED_NAME = "未分类";

    Map<String, Object> listCategoryTabs(String actorUsername, boolean actorIsManager) throws Exception;

    Map<String, Object> createCategory(String name, String ownerUsername) throws Exception;

    void deleteCategory(long categoryId, String actorUsername, boolean actorIsManager) throws Exception;

    Map<String, Object> renameCategory(long categoryId, String newName, String actorUsername, boolean actorIsManager);

    void reorderCategories(java.util.List<Long> orderedCategoryIds, String actorUsername, boolean actorIsManager);

    Map<String, Object> listItemsPage(Long categoryId, boolean uncategorizedOnly, String keyword,
                                      int pageNum, int pageSize,
                                      String actorUsername, boolean actorIsManager) throws Exception;

    Map<String, Object> uploadNew(MultipartFile file, Long categoryId, String remark, String operator,
                                  String ownerUsername, boolean actorIsManager) throws Exception;

    Map<String, Object> replaceContent(long itemId, MultipartFile file, String remark, String operator,
                                       String actorUsername, boolean actorIsManager) throws Exception;

    Map<String, Object> updateItemMeta(long itemId, Long categoryId, String remark,
                                       String actorUsername, boolean actorIsManager) throws Exception;

    void deleteItem(long itemId, String actorUsername, boolean actorIsManager) throws Exception;

    Map<String, Object> listTrashPage(String keyword, int pageNum, int pageSize,
                                      String actorUsername, boolean actorIsManager) throws Exception;

    Map<String, Object> restoreItem(long itemId, String actorUsername, boolean actorIsManager);

    void purgeItem(long itemId, String actorUsername, boolean actorIsManager) throws Exception;

    Map<String, Object> listOperationLogs(String keyword, int pageNum, int pageSize,
                                          String actorUsername, boolean actorIsManager) throws Exception;

    Map<String, Object> copyItem(long itemId, Long targetCategoryId, String remark,
                                 String operator, String actorUsername, boolean actorIsManager) throws Exception;

    List<Map<String, Object>> listVersions(long itemId, String actorUsername, boolean actorIsManager) throws Exception;

    Map<String, Object> rollbackToVersion(long itemId, int versionNo, String actorUsername, boolean actorIsManager);

    FileVaultDownload getDownload(long itemId, Integer versionNo,
                                  String actorUsername, boolean actorIsManager) throws Exception;

    List<Map<String, Object>> getCategoryAcl(long categoryId, String actorUsername, boolean actorIsManager);

    void saveCategoryAcl(long categoryId, List<Map<String, Object>> entries,
                         String actorUsername, boolean actorIsManager);

    List<Map<String, Object>> listUserOptions();

    class FileVaultDownload {
        private final String fileName;
        private final byte[] data;

        public FileVaultDownload(String fileName, byte[] data) {
            this.fileName = fileName;
            this.data = data;
        }

        public String getFileName() {
            return fileName;
        }

        public byte[] getData() {
            return data;
        }
    }
}
