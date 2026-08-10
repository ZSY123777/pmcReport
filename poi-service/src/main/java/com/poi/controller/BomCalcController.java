package com.poi.controller;

import com.poi.common.Result;
import com.poi.service.BomCalcService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

/**
 * BOM大替代组计算接口控制器
 * 
 * @author poi-service
 */
@Slf4j
@RestController
@RequestMapping("/bomCalc")
public class BomCalcController {
    
    @Autowired
    private BomCalcService bomCalcService;
    
    /**
     * 导入Excel文件并计算大替代组
     * 
     * @param file Excel文件
     * @return 处理结果，包含文件ID
     */
    @PostMapping("/calculate")
    public Result<Map<String, Object>> calculateBomCalc(
            @RequestParam("file") MultipartFile file) {
        try {
            log.info("收到BOM计算请求");
            log.info("文件名：{}", file.getOriginalFilename());
            log.info("文件大小：{} KB", file.getSize() / 1024);
            
            if (file.isEmpty()) {
                log.warn("文件为空");
                return Result.error("文件不能为空");
            }
            
            String fileName = file.getOriginalFilename();
            if (fileName == null || (!fileName.endsWith(".xlsx") && !fileName.endsWith(".xls"))) {
                log.warn("文件格式不正确：{}", fileName);
                return Result.error("只支持Excel文件格式(.xlsx, .xls)");
            }
            
            // 计算大替代组并保存文件
            Map<String, Object> result = bomCalcService.calculateBomCalc(file);
            
            log.info("✅ BOM计算完成，文件ID：{}", result.get("file_id"));
            return Result.success("计算成功", result);
            
        } catch (Exception e) {
            log.error("❌ BOM计算失败", e);
            log.error("错误类型: {}", e.getClass().getName());
            log.error("错误信息: {}", e.getMessage());
            return Result.error("计算失败: " + e.getMessage());
        }
    }
    
    /**
     * 下载处理后的Excel文件
     * 
     * @param fileId 文件ID
     * @return 文件流
     */
    @GetMapping("/download/{fileId}")
    public org.springframework.http.ResponseEntity<byte[]> downloadFile(@PathVariable Integer fileId) {
        try {
            return bomCalcService.downloadFile(fileId);
        } catch (Exception e) {
            log.error("下载文件失败", e);
            return org.springframework.http.ResponseEntity.notFound().build();
        }
    }
}

