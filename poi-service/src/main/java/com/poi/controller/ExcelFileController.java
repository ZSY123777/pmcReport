package com.poi.controller;

import com.poi.common.Result;
import com.poi.entity.ExcelFile;
import com.poi.service.ExcelFileService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Excel文件存储控制器
 * 用于Excel文件的上传和下载
 * 
 * @author poi-service
 */
@Slf4j
@RestController
@RequestMapping("/excel")
public class ExcelFileController {
    
    private static final int DOWNLOAD_CHUNK_SIZE = 64 * 1024;
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Autowired
    private ExcelFileService excelFileService;

    private static String formatTime(LocalDateTime t) {
        return t == null ? null : t.format(TIME_FMT);
    }

    private static void putFileMeta(Map<String, Object> fileInfo, ExcelFile file) {
        fileInfo.put("id", file.getId());
        fileInfo.put("file_name", file.getFileName());
        fileInfo.put("content_type", file.getContentType());
        String timeText = formatTime(file.getUploadTime());
        fileInfo.put("upload_time", timeText);
        fileInfo.put("integrate_time", timeText);
        fileInfo.put("file_category", file.getFileCategory());
        Integer elapsedMs = file.getElapsedMs();
        fileInfo.put("elapsed_ms", elapsedMs);
        fileInfo.put("elapsed_text", formatElapsedText(elapsedMs));
    }

    private static String formatElapsedText(Integer elapsedMs) {
        if (elapsedMs == null || elapsedMs < 0) {
            return null;
        }
        if (elapsedMs < 1000) {
            return elapsedMs + " 毫秒";
        }
        double sec = elapsedMs / 1000.0;
        if (sec < 60) {
            return String.format(java.util.Locale.ROOT, "%.1f 秒", sec);
        }
        int min = elapsedMs / 60000;
        int remSec = Math.round((elapsedMs % 60000) / 1000f);
        if (remSec > 0) {
            return min + " 分 " + remSec + " 秒";
        }
        return min + " 分";
    }
    
    /**
     * 上传Excel文件并保存到数据库（原样存储）
     * URL: /api/excel/upload
     * Method: POST
     */
    @PostMapping("/upload")
    public Result<Map<String, Object>> uploadExcelFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "category", required = false) String category) {
        try {
            if (file.isEmpty()) {
                return Result.error("文件不能为空");
            }
            
            // 验证文件类型
            String fileName = file.getOriginalFilename();
            if (fileName == null || (!fileName.endsWith(".xlsx") && !fileName.endsWith(".xls"))) {
                return Result.error("只支持Excel文件格式(.xlsx, .xls)");
            }
            
            // 验证文件大小（50MB）
            if (file.getSize() > 50 * 1024 * 1024) {
                return Result.error("文件大小不能超过50MB");
            }
            
            // 保存文件到数据库（可选 category：如 demand_plan_export）
            Integer fileId = excelFileService.uploadFile(file, category);
            
            Map<String, Object> result = new HashMap<>();
            result.put("file_id", fileId);
            result.put("file_name", fileName);
            
            log.info("Excel文件上传成功，文件ID：{}，文件名：{}", fileId, fileName);
            return Result.success("Upload success", result);
            
        } catch (Exception e) {
            log.error("上传Excel文件失败", e);
            return Result.error("上传失败: " + e.getMessage());
        }
    }
    
    /**
     * 查询文件信息（不包含文件内容）
     * URL: /api/excel/file/{file_id}
     * Method: GET
     */
    @GetMapping("/file/{file_id}")
    public Result<Map<String, Object>> getFileInfo(@PathVariable("file_id") Integer fileId) {
        try {
            ExcelFile excelFile = excelFileService.getFileById(fileId);
            Map<String, Object> fileInfo = new HashMap<>();
            putFileMeta(fileInfo, excelFile);
            return Result.success("查询成功", fileInfo);
        } catch (Exception e) {
            log.error("查询文件信息失败，文件ID：{}", fileId, e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }
    
    /**
     * 查询文件列表
     * URL: /api/excel/files
     * Method: GET
     */
    @GetMapping("/files")
    public Result<List<Map<String, Object>>> getFileList(
            @RequestParam(value = "category", required = false) String category) {
        try {
            List<com.poi.entity.ExcelFile> files = (category != null && !category.isBlank())
                    ? excelFileService.getFilesByCategory(category.trim())
                    : excelFileService.getAllFiles();
            List<Map<String, Object>> result = new ArrayList<>();
            for (com.poi.entity.ExcelFile file : files) {
                Map<String, Object> fileInfo = new HashMap<>();
                putFileMeta(fileInfo, file);
                // 不返回文件内容，只返回元数据
                result.add(fileInfo);
            }
            return Result.success("查询成功", result);
        } catch (Exception e) {
            log.error("查询文件列表失败", e);
            return Result.error("查询失败: " + e.getMessage());
        }
    }
    
    /**
     * 下载Excel文件
     * URL: /api/excel/download/{file_id}
     * Method: GET
     */
    @GetMapping("/download/{file_id}")
    public void downloadExcelFile(@PathVariable("file_id") Integer fileId,
                                   HttpServletResponse response) {
        try {
            ExcelFile excelFile = excelFileService.getFileById(fileId);
            byte[] fileData = excelFile.getFileData();
            if (fileData == null || fileData.length == 0) {
                writeDownloadError(response, HttpServletResponse.SC_NOT_FOUND, "文件内容为空");
                return;
            }

            String fileName = excelFile.getFileName();
            log.info("准备下载文件，文件ID：{}，原文件名：{}，大小：{} bytes", fileId, fileName, fileData.length);

            String contentType = excelFile.getContentType();
            if (contentType == null || contentType.isEmpty()) {
                contentType = guessExcelContentType(fileName);
            }
            response.setContentType(contentType);
            response.setContentLength(fileData.length);
            response.setHeader("Content-Disposition", buildAttachmentDisposition(fileName));

            OutputStream out = response.getOutputStream();
            for (int offset = 0; offset < fileData.length; offset += DOWNLOAD_CHUNK_SIZE) {
                int len = Math.min(DOWNLOAD_CHUNK_SIZE, fileData.length - offset);
                out.write(fileData, offset, len);
            }
            out.flush();

            log.info("Excel文件下载成功，文件ID：{}，文件名：{}", fileId, fileName);
        } catch (Exception e) {
            log.error("下载Excel文件失败，文件ID：{}", fileId, e);
            writeDownloadError(response, HttpServletResponse.SC_INTERNAL_SERVER_ERROR,
                    "下载失败: " + e.getMessage());
        }
    }

    private static String buildAttachmentDisposition(String fileName) {
        String safeName = fileName == null ? "download.xlsx" : fileName;
        String encodedFileName = URLEncoder.encode(safeName, StandardCharsets.UTF_8).replace("+", "%20");
        String asciiFallback = safeName.replaceAll("[^\\x00-\\x7F]", "_");
        if (asciiFallback.isEmpty()) {
            asciiFallback = "download.xlsx";
        }
        return String.format("attachment; filename=\"%s\"; filename*=UTF-8''%s", asciiFallback, encodedFileName);
    }

    private static String guessExcelContentType(String fileName) {
        if (fileName != null && fileName.toLowerCase().endsWith(".xlsm")) {
            return "application/vnd.ms-excel.sheet.macroEnabled.12";
        }
        return "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    }

    private static void writeDownloadError(HttpServletResponse response, int status, String message) {
        if (response.isCommitted()) {
            log.warn("下载响应已提交，无法写错误体: {}", message);
            return;
        }
        try {
            response.resetBuffer();
            response.setStatus(status);
            response.setContentType("application/json;charset=UTF-8");
            String safe = message == null ? "下载失败" : message.replace("\"", "'");
            response.getWriter().write("{\"error\":\"" + safe + "\"}");
            response.getWriter().flush();
        } catch (IOException ioException) {
            log.error("写入下载错误响应失败", ioException);
        }
    }

    /**
     * 导出：在存储的文件流中追加三个 sheet（光学、PCBA、项目BOM）后再输出
     * URL: /api/excel/export-with-sheets/{file_id}?year=2026
     * Method: GET
     */
    @GetMapping("/export-with-sheets/{file_id}")
    public void exportWithSheets(
            @PathVariable("file_id") Integer fileId,
            @RequestParam(value = "year", required = false) Integer year,
            HttpServletResponse response) {
        try {
            ExcelFile excelFile = excelFileService.getFileById(fileId);
            byte[] data = excelFileService.exportWithLplanSheets(fileId, year);
            String fileName = excelFile.getFileName();
            if (fileName == null || !fileName.toLowerCase().endsWith(".xlsx")) {
                fileName = (fileName != null ? fileName : "export") + ".xlsx";
            }
            String encodedFileName = URLEncoder.encode(fileName, StandardCharsets.UTF_8.toString()).replaceAll("\\+", "%20");
            String asciiFallback = fileName.replaceAll("[^\\x00-\\x7F]", "_");
            if (asciiFallback.isEmpty()) asciiFallback = "export.xlsx";
            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setCharacterEncoding("UTF-8");
            response.setHeader("Content-Disposition", "attachment; filename=\"" + asciiFallback + "\"; filename*=UTF-8''" + encodedFileName);
            response.setContentLength(data.length);
            response.getOutputStream().write(data);
            response.getOutputStream().flush();
            log.info("导出（含光学/PCBA/BOM sheet）成功，文件ID：{}", fileId);
        } catch (Exception e) {
            log.error("导出（含 sheet）失败，文件ID：{}", fileId, e);
            try {
                response.setStatus(HttpServletResponse.SC_INTERNAL_SERVER_ERROR);
                response.setContentType("application/json;charset=UTF-8");
                response.getWriter().write("{\"error\":\"导出失败: " + e.getMessage() + "\"}");
            } catch (IOException ioException) {
                log.error("写入错误响应失败", ioException);
            }
        }
    }
    
    /**
     * 获取Excel文件二进制数据（用于前端预览，如luckysheet）
     * URL: /api/excel/preview/{file_id}
     * Method: GET
     * 返回Base64编码的文件数据
     */
    @GetMapping("/preview/{file_id}")
    public Result<Map<String, Object>> previewExcelFile(@PathVariable("file_id") Integer fileId) {
        try {
            // 获取文件信息
            ExcelFile excelFile = excelFileService.getFileById(fileId);
            
            // 将文件数据转换为Base64
            String base64Data = java.util.Base64.getEncoder().encodeToString(excelFile.getFileData());
            
            Map<String, Object> result = new HashMap<>();
            result.put("file_id", fileId);
            result.put("file_name", excelFile.getFileName());
            result.put("content_type", excelFile.getContentType());
            result.put("file_data", base64Data); // Base64编码的文件数据
            
            log.info("获取文件预览数据成功，文件ID：{}，文件名：{}", fileId, excelFile.getFileName());
            return Result.success("获取成功", result);
            
        } catch (Exception e) {
            log.error("获取文件预览数据失败，文件ID：{}", fileId, e);
            return Result.error("获取失败: " + e.getMessage());
        }
    }
}

