package com.poi.controller;

import com.poi.common.Result;
import com.poi.entity.ExcelAppDocument;
import com.poi.service.ExcelAppDocumentService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Excel 用户端独立接口（与需求计划等业务解耦）
 * 整本工作簿原样上传/下载，保留公式、样式、合并单元格、VBA 等。
 *
 * Base: /poi-api/excel-app
 */
@Slf4j
@RestController
@RequestMapping("/excel-app")
public class ExcelAppClientController {

    @Autowired
    private ExcelAppDocumentService excelAppDocumentService;

    /**
     * 新增：注册 docKey 并保存首版工作簿
     * POST /excel-app/documents?docKey=xxx&remark=
     * multipart: file
     */
    @PostMapping("/documents")
    public Result<Map<String, Object>> create(
            @RequestParam("docKey") String docKey,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "remark", required = false) String remark,
            @RequestParam(value = "createdBy", required = false) String createdBy) {
        try {
            Map<String, Object> meta = excelAppDocumentService.create(docKey, file, remark, createdBy);
            return Result.success("新增成功", meta);
        } catch (Exception e) {
            log.error("excel-app 新增失败 docKey={}", docKey, e);
            return Result.error(e.getMessage());
        }
    }

    /**
     * 新增任意类型文件（二进制原样存储，不限 Excel）
     */
    @PostMapping("/documents/any")
    public Result<Map<String, Object>> createAny(
            @RequestParam("docKey") String docKey,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "remark", required = false) String remark,
            @RequestParam(value = "createdBy", required = false) String createdBy) {
        try {
            Map<String, Object> meta = excelAppDocumentService.createAnyFile(
                    normalizeDocKey(docKey), file, remark, createdBy);
            return Result.success("上传成功", meta);
        } catch (Exception e) {
            log.error("excel-app 任意文件上传失败 docKey={}", docKey, e);
            return Result.error(e.getMessage());
        }
    }

    /**
     * 仅更新 remark（大类/备注等），不替换文件内容
     */
    @PatchMapping("/documents/meta")
    public Result<Map<String, Object>> patchMeta(
            @RequestParam("docKey") String docKey,
            @RequestParam("remark") String remark,
            @RequestParam(value = "updatedBy", required = false) String updatedBy) {
        try {
            Map<String, Object> meta = excelAppDocumentService.updateRemarkMeta(
                    normalizeDocKey(docKey), remark, updatedBy);
            return Result.success("已保存", meta);
        } catch (Exception e) {
            log.error("excel-app 更新元数据失败 docKey={}", docKey, e);
            return Result.error(e.getMessage());
        }
    }

    /**
     * 修改：覆盖工作簿二进制（版本号+1）
     */
    @PutMapping("/documents/{docKey}/content")
    public Result<Map<String, Object>> update(
            @PathVariable("docKey") String docKey,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "updatedBy", required = false) String updatedBy) {
        try {
            Map<String, Object> meta = excelAppDocumentService.updateContent(docKey, file, updatedBy);
            return Result.success("修改成功", meta);
        } catch (Exception e) {
            log.error("excel-app 修改失败 docKey={}", docKey, e);
            return Result.error(e.getMessage());
        }
    }

    /**
     * VBA 直连：新增（docKey 用 query，支持中文 Sheet 名）
     */
    @PostMapping(value = "/documents/create-raw", consumes = "application/octet-stream")
    public Result<Map<String, Object>> createRawByQuery(
            @RequestParam("docKey") String docKey,
            @RequestBody byte[] body,
            @RequestHeader(value = "X-File-Name", required = false) String fileName,
            @RequestHeader(value = "Content-Type", required = false) String contentType,
            @RequestParam(value = "remark", required = false) String remark,
            @RequestParam(value = "createdBy", required = false) String createdBy) {
        try {
            Map<String, Object> meta = excelAppDocumentService.createContentBytes(
                    normalizeDocKey(docKey), body, fileName, contentType, remark, createdBy);
            return Result.success("新增成功", meta);
        } catch (Exception e) {
            log.error("excel-app raw 新增失败 docKey={}", docKey, e);
            return Result.error(e.getMessage());
        }
    }

    /**
     * VBA 直连：新增整本工作簿（二进制原样，路径 docKey 兼容）
     */
    @PostMapping(value = "/documents/{docKey}/create-raw", consumes = "application/octet-stream")
    public Result<Map<String, Object>> createRaw(
            @PathVariable("docKey") String docKey,
            @RequestBody byte[] body,
            @RequestHeader(value = "X-File-Name", required = false) String fileName,
            @RequestHeader(value = "Content-Type", required = false) String contentType,
            @RequestParam(value = "remark", required = false) String remark,
            @RequestParam(value = "createdBy", required = false) String createdBy) {
        try {
            Map<String, Object> meta = excelAppDocumentService.createContentBytes(
                    normalizeDocKey(docKey), body, fileName, contentType, remark, createdBy);
            return Result.success("新增成功", meta);
        } catch (Exception e) {
            log.error("excel-app raw 新增失败 docKey={}", docKey, e);
            return Result.error(e.getMessage());
        }
    }

    /**
     * VBA 直连：覆盖（docKey 用 query）
     */
    @PutMapping(value = "/documents/content/raw", consumes = "application/octet-stream")
    public Result<Map<String, Object>> updateRawByQuery(
            @RequestParam("docKey") String docKey,
            @RequestBody byte[] body,
            @RequestHeader(value = "X-File-Name", required = false) String fileName,
            @RequestHeader(value = "Content-Type", required = false) String contentType,
            @RequestParam(value = "remark", required = false) String remark,
            @RequestParam(value = "updatedBy", required = false) String updatedBy) {
        try {
            Map<String, Object> meta = excelAppDocumentService.updateContentBytes(
                    normalizeDocKey(docKey), body, fileName, contentType, remark, updatedBy);
            return Result.success("修改成功", meta);
        } catch (Exception e) {
            log.error("excel-app raw 修改失败 docKey={}", docKey, e);
            return Result.error(e.getMessage());
        }
    }

    /**
     * VBA 直连：application/octet-stream 上传整本文件（路径 docKey 兼容）
     */
    @PutMapping(value = "/documents/{docKey}/content/raw", consumes = "application/octet-stream")
    public Result<Map<String, Object>> updateRaw(
            @PathVariable("docKey") String docKey,
            @RequestBody byte[] body,
            @RequestHeader(value = "X-File-Name", required = false) String fileName,
            @RequestHeader(value = "Content-Type", required = false) String contentType,
            @RequestParam(value = "remark", required = false) String remark,
            @RequestParam(value = "updatedBy", required = false) String updatedBy) {
        try {
            Map<String, Object> meta = excelAppDocumentService.updateContentBytes(
                    normalizeDocKey(docKey), body, fileName, contentType, remark, updatedBy);
            return Result.success("修改成功", meta);
        } catch (Exception e) {
            log.error("excel-app raw 修改失败 docKey={}", docKey, e);
            return Result.error(e.getMessage());
        }
    }

    /**
     * 查询元数据（推荐：query 传 docKey，避免中文路径编码问题）
     */
    /**
     * 是否存在（不刷 ERROR 栈，供 VBA 上传前/下载前检查）
     */
    @GetMapping("/documents/exists")
    public Result<Map<String, Object>> existsByQuery(
            @RequestParam("docKey") String docKey,
            @RequestParam(value = "versionNo", required = false) Integer versionNo) {
        try {
            boolean exists = excelAppDocumentService.existsVersion(normalizeDocKey(docKey), versionNo);
            Map<String, Object> data = new LinkedHashMap<>();
            data.put("exists", exists);
            data.put("docKey", normalizeDocKey(docKey));
            if (versionNo != null && versionNo > 0) {
                data.put("versionNo", versionNo);
            }
            return Result.success("查询成功", data);
        } catch (Exception e) {
            log.error("excel-app exists 失败 docKey={}", docKey, e);
            return Result.error(e.getMessage());
        }
    }

    @GetMapping("/documents/meta")
    public Result<Map<String, Object>> metaByQuery(@RequestParam("docKey") String docKey) {
        try {
            return Result.success("查询成功", excelAppDocumentService.getMeta(normalizeDocKey(docKey)));
        } catch (Exception e) {
            if (isNotFound(e)) {
                log.warn("excel-app 文档不存在 docKey={}", docKey);
            } else {
                log.error("excel-app 查询元数据失败 docKey={}", docKey, e);
            }
            return Result.error(e.getMessage());
        }
    }

    /**
     * 查询元数据（路径变量，兼容旧调用）
     */
    @GetMapping("/documents/{docKey}")
    public Result<Map<String, Object>> meta(@PathVariable("docKey") String docKey) {
        try {
            return Result.success("查询成功", excelAppDocumentService.getMeta(normalizeDocKey(docKey)));
        } catch (Exception e) {
            log.error("excel-app 查询元数据失败 docKey={}", docKey, e);
            return Result.error(e.getMessage());
        }
    }

    /**
     * 文档列表（仅元数据字段，不含 file_data）
     */
    @GetMapping("/documents")
    public Result<List<Map<String, Object>>> list(
            @RequestParam(value = "prefix", required = false) String prefix) {
        try {
            if (StringUtils.hasText(prefix)) {
                return Result.success("查询成功", excelAppDocumentService.listMetaDocByDocKeyPrefix(prefix));
            }
            return Result.success("查询成功", excelAppDocumentService.listActiveMeta());
        } catch (Exception e) {
            log.error("excel-app 列表失败", e);
            return Result.error(e.getMessage());
        }
    }

    /**
     * 版本列表（当前 + 历史，仅元数据）
     */
    @GetMapping("/documents/versions")
    public Result<List<Map<String, Object>>> versions(@RequestParam("docKey") String docKey) {
        try {
            return Result.success("查询成功", excelAppDocumentService.listVersionMetas(normalizeDocKey(docKey)));
        } catch (Exception e) {
            log.error("excel-app 版本列表失败 docKey={}", docKey, e);
            return Result.error(e.getMessage());
        }
    }

    /**
     * 刷新列表：按 baseKey 列出各 Sheet 元数据（不含 file_data；下载走 /documents/download）
     */
    @GetMapping("/documents/sheets")
    public Result<List<Map<String, Object>>> sheetsByBase(@RequestParam("baseKey") String baseKey) {
        try {
            return Result.success("查询成功", excelAppDocumentService.listSheetMetasByBaseKey(normalizeDocKey(baseKey)));
        } catch (Exception e) {
            log.error("excel-app Sheet 列表失败 baseKey={}", baseKey, e);
            return Result.error(e.getMessage());
        }
    }

    /**
     * 下载二进制（仅此接口及路径下载会查询 file_data）
     */
    @GetMapping("/documents/download")
    public void downloadByQuery(
            @RequestParam("docKey") String docKey,
            @RequestParam(value = "versionNo", required = false) Integer versionNo,
            HttpServletResponse response) {
        downloadInternal(normalizeDocKey(docKey), versionNo, response);
    }

    /**
     * 下载整本工作簿（路径 docKey 兼容）
     */
    @GetMapping("/documents/{docKey}/download")
    public void download(
            @PathVariable("docKey") String docKey,
            @RequestParam(value = "versionNo", required = false) Integer versionNo,
            HttpServletResponse response) {
        downloadInternal(normalizeDocKey(docKey), versionNo, response);
    }

    private void downloadInternal(String docKey, Integer versionNo, HttpServletResponse response) {
        try {
            ExcelAppDocument doc = excelAppDocumentService.getForDownload(docKey, versionNo);
            String fileName = doc.getFileName();
            String encoded = URLEncoder.encode(fileName, StandardCharsets.UTF_8).replaceAll("\\+", "%20");
            String asciiFallback = fileName.replaceAll("[^\\x00-\\x7F]", "_");
            if (!StringUtils.hasText(asciiFallback)) {
                asciiFallback = "workbook.xlsm";
            }
            // 二进制原样输出：禁止 setCharacterEncoding，否则 xlsm 字节会被破坏
            response.setContentType("application/octet-stream");
            response.setHeader("Content-Disposition",
                    String.format("attachment; filename=\"%s\"; filename*=UTF-8''%s", asciiFallback, encoded));
            response.setContentLength(doc.getFileData().length);
            response.getOutputStream().write(doc.getFileData());
            response.getOutputStream().flush();
        } catch (Exception e) {
            if (isNotFound(e)) {
                log.warn("excel-app 下载文档不存在 docKey={}", docKey);
                writeError(response, HttpServletResponse.SC_NOT_FOUND, e.getMessage());
            } else {
                log.error("excel-app 下载失败 docKey={}", docKey, e);
                writeError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR, e.getMessage());
            }
        }
    }

    /**
     * 删除（软删，query docKey）
     */
    @DeleteMapping("/documents/remove")
    public Result<Void> deleteByQuery(@RequestParam("docKey") String docKey) {
        try {
            excelAppDocumentService.delete(normalizeDocKey(docKey));
            return Result.success("删除成功", null);
        } catch (Exception e) {
            log.error("excel-app 删除失败 docKey={}", docKey, e);
            return Result.error(e.getMessage());
        }
    }

    /**
     * 删除（软删，路径兼容）
     */
    @DeleteMapping("/documents/{docKey}")
    public Result<Void> delete(@PathVariable("docKey") String docKey) {
        try {
            excelAppDocumentService.delete(normalizeDocKey(docKey));
            return Result.success("删除成功", null);
        } catch (Exception e) {
            log.error("excel-app 删除失败 docKey={}", docKey, e);
            return Result.error(e.getMessage());
        }
    }

    /** 清理路径/query 误解析产生的前导 ?、空格等 */
    private String normalizeDocKey(String docKey) {
        if (!StringUtils.hasText(docKey)) {
            return docKey;
        }
        String s = docKey.trim();
        while (s.startsWith("?")) {
            s = s.substring(1).trim();
        }
        try {
            s = URLDecoder.decode(s, StandardCharsets.UTF_8.name());
        } catch (Exception ignored) {
        }
        s = s.replace("\uFEFF", "").replace("\u00A0", "");
        return s.trim();
    }

    private boolean isNotFound(Exception e) {
        return e instanceof IllegalArgumentException
                && e.getMessage() != null
                && e.getMessage().contains("不存在");
    }

    private void writeError(HttpServletResponse response, int status, String message) {
        try {
            response.setStatus(status);
            response.setContentType("application/json;charset=UTF-8");
            response.getWriter().write("{\"code\":" + status + ",\"message\":\"" + message.replace("\"", "\\\"") + "\"}");
        } catch (IOException ignored) {
        }
    }
}
