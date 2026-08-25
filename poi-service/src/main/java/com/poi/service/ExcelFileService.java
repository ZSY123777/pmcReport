package com.poi.service;

import com.poi.entity.ExcelFile;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * Excel文件服务接口
 */
public interface ExcelFileService {

    /**
     * Allocate 瓶颈页「全员公共模板」在 excel_files 表中的分类标识（覆盖式更新，全局仅保留一条有效记录）。
     */
    String CATEGORY_ALLOCATE_SHARED_TEMPLATE = "allocate_shared_template";

    /**
     * 上传并保存Excel文件（无分类）
     * @param file 文件对象
     * @return 文件ID
     */
    Integer uploadFile(MultipartFile file) throws Exception;
    
    /**
     * 根据文件ID获取文件信息
     * @param fileId 文件ID
     * @return 文件实体
     */
    ExcelFile getFileById(Integer fileId) throws Exception;
    
    /**
     * 获取所有文件列表
     * @return 文件列表
     */
    List<ExcelFile> getAllFiles() throws Exception;

    /**
     * 按业务分类获取文件列表（不含二进制）
     */
    List<ExcelFile> getFilesByCategory(String category) throws Exception;

    /**
     * 上传并保存，可带业务分类
     */
    Integer uploadFile(MultipartFile file, String fileCategory) throws Exception;

    /**
     * 导出时在文件流中追加三个 sheet：光学、PCBA、项目BOM（基础数据），再输出为文件流
     */
    byte[] exportWithLplanSheets(Integer fileId, Integer year) throws Exception;

    /**
     * 仅生成光学/PCBA/项目BOM 三表工作簿（飞书 LPlan 导出无上传文件时使用）
     */
    byte[] exportLplanSheetsWorkbook(Integer year) throws Exception;

    /**
     * 以覆盖方式保存 Allocate 公共模板：先删除该分类下历史记录，再写入新文件（全员可下载）。
     */
    void replaceAllocateSharedTemplate(MultipartFile file) throws Exception;

    /**
     * 读取当前 Allocate 公共模板（含 file_data）；不存在时返回 null。
     */
    ExcelFile getAllocateSharedTemplateWithDataOrNull() throws Exception;
}

