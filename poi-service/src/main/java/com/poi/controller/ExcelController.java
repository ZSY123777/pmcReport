package com.poi.controller;

import com.poi.common.Result;
import com.poi.service.ExcelService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletResponse;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Excel处理控制器
 * 
 * @author poi-service
 */
@Slf4j
@RestController
@RequestMapping("/excel")
public class ExcelController {
    
    @Autowired
    private ExcelService excelService;
    
    /**
     * 上传并读取Excel文件
     */
    @PostMapping("/read")
    public Result<List<Map<String, Object>>> uploadExcel(@RequestParam("file") MultipartFile file) {
        try {
            if (file.isEmpty()) {
                return Result.error("文件不能为空");
            }
            
            String fileName = file.getOriginalFilename();
            if (fileName == null || (!fileName.endsWith(".xlsx") && !fileName.endsWith(".xls"))) {
                return Result.error("只支持Excel文件格式(.xlsx, .xls)");
            }
            
            List<Map<String, Object>> data = excelService.readExcel(file);
            return Result.success("文件上传成功", data);
        } catch (Exception e) {
            log.error("上传Excel文件失败", e);
            return Result.error("上传失败: " + e.getMessage());
        }
    }
    
    /**
     * 导入Excel数据到数据库
     */
    @PostMapping("/import")
    public Result<List<Map<String, Object>>> importExcel(@RequestParam("file") MultipartFile file) {
        try {
            if (file.isEmpty()) {
                return Result.error("文件不能为空");
            }
            
            List<Map<String, Object>> data = excelService.importExcel(file);
            // 这里可以添加保存到数据库的逻辑
            
            return Result.success("导入成功，共 " + data.size() + " 条数据", data);
        } catch (Exception e) {
            log.error("导入Excel文件失败", e);
            return Result.error("导入失败: " + e.getMessage());
        }
    }
    
    /**
     * 导出Excel文件
     */
    @PostMapping("/export")
    public void exportExcel(@RequestBody(required = false) List<Map<String, Object>> data, 
                            HttpServletResponse response) {
        try {
            // 如果没有传入数据，使用示例数据
            if (data == null || data.isEmpty()) {
                data = createSampleData();
            }
            
            String fileName = "export_" + System.currentTimeMillis();
            excelService.exportExcel(response, data, fileName);
        } catch (Exception e) {
            log.error("导出Excel文件失败", e);
        }
    }
    
    /**
     * 下载Excel模板
     */
    @GetMapping("/template")
    public void downloadTemplate(HttpServletResponse response) {
        try {
            List<Map<String, Object>> templateData = new ArrayList<>();
            Map<String, Object> header = new HashMap<>();
            header.put("姓名", "");
            header.put("年龄", "");
            header.put("邮箱", "");
            header.put("电话", "");
            templateData.add(header);
            
            excelService.exportExcel(response, templateData, "template");
        } catch (Exception e) {
            log.error("下载模板失败", e);
        }
    }
    
    /**
     * 创建示例数据
     */
    private List<Map<String, Object>> createSampleData() {
        List<Map<String, Object>> data = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            Map<String, Object> row = new HashMap<>();
            row.put("姓名", "用户" + i);
            row.put("年龄", 20 + i);
            row.put("邮箱", "user" + i + "@example.com");
            row.put("电话", "1380000000" + i);
            data.add(row);
        }
        return data;
    }
}

