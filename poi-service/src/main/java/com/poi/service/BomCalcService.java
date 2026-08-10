package com.poi.service;

import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

/**
 * BOM大替代组计算服务接口
 */
public interface BomCalcService {
    
    /**
     * 计算BOM大替代组
     * 从Excel文件的第二行开始，读取B列（BOM号）、F列（料号）、O列（替代组），
     * 计算大替代组并写入Q列，然后保存处理后的文件
     * 
     * @param file Excel文件
     * @return 处理结果，包含文件ID和文件名
     * @throws Exception 处理异常
     */
    Map<String, Object> calculateBomCalc(MultipartFile file) throws Exception;
    
    /**
     * 下载处理后的Excel文件
     * 
     * @param fileId 文件ID
     * @return 文件响应
     * @throws Exception 下载异常
     */
    ResponseEntity<byte[]> downloadFile(Integer fileId) throws Exception;
}

