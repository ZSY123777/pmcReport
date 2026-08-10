package com.poi.service;

import org.springframework.web.multipart.MultipartFile;

import javax.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Map;

/**
 * Excel处理服务接口
 * 
 * @author poi-service
 */
public interface ExcelService {
    
    /**
     * 导入Excel文件
     * 
     * @param file Excel文件
     * @return 导入结果
     */
    List<Map<String, Object>> importExcel(MultipartFile file) throws Exception;
    
    /**
     * 导出Excel文件
     * 
     * @param response HTTP响应
     * @param data 要导出的数据
     * @param fileName 文件名
     */
    void exportExcel(HttpServletResponse response, List<Map<String, Object>> data, String fileName) throws Exception;
    
    /**
     * 读取Excel文件内容
     * 
     * @param file Excel文件
     * @return Excel内容
     */
    List<Map<String, Object>> readExcel(MultipartFile file) throws Exception;
}

