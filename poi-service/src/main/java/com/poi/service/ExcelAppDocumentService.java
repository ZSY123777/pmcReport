package com.poi.service;

import com.poi.entity.ExcelAppDocument;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/**
 * Excel 用户端文档服务（整本 xlsm/xlsx 原样存取）
 */
public interface ExcelAppDocumentService {

    long MAX_FILE_SIZE = 50L * 1024 * 1024;

    Map<String, Object> create(String docKey, MultipartFile file, String remark, String createdBy) throws Exception;

    /** 任意类型文件（不限 Excel 扩展名） */
    Map<String, Object> createAnyFile(String docKey, MultipartFile file, String remark, String createdBy) throws Exception;

    Map<String, Object> createContentBytes(String docKey, byte[] data, String fileName, String contentType, String remark, String createdBy) throws Exception;

    Map<String, Object> updateContent(String docKey, MultipartFile file, String updatedBy) throws Exception;

    Map<String, Object> updateContentBytes(String docKey, byte[] data, String fileName, String contentType,
                                         String remark, String updatedBy) throws Exception;

    ExcelAppDocument getActiveForDownload(String docKey) throws Exception;

    ExcelAppDocument getForDownload(String docKey, Integer versionNo) throws Exception;

    Map<String, Object> getMeta(String docKey) throws Exception;

    /** 仅更新 remark（大类/备注等元数据），不替换文件 */
    Map<String, Object> updateRemarkMeta(String docKey, String remark, String updatedBy) throws Exception;

    List<Map<String, Object>> listActiveMeta() throws Exception;

    /** 按 doc_key 前缀列出元数据（含 fileName/fileSize，不含 file_data） */
    List<Map<String, Object>> listMetaDocByDocKeyPrefix(String prefix) throws Exception;

    /** 当前版 + 历史版元数据（不含 file_data），按 versionNo 降序 */
    List<Map<String, Object>> listVersionMetas(String docKey) throws Exception;

    /** 某主 docKey 下各 Sheet 子键元数据（doc_key = baseKey__sheetName） */
    List<Map<String, Object>> listSheetMetasByBaseKey(String baseKey) throws Exception;

    void delete(String docKey) throws Exception;

    boolean existsActive(String docKey) throws Exception;

    boolean existsVersion(String docKey, Integer versionNo) throws Exception;
}
