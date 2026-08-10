package com.poi.service;

import org.springframework.web.multipart.MultipartFile;

/**
 * Excel分析服务接口
 * 
 * @author poi-service
 */
public interface ExcelAnalysisService {
    
    /**
     * 分析Excel文件并生成MD文档
     * 
     * @param file Excel文件
     * @param time 上传时间
     * @param remark 备注
     * @return MD文档内容
     */
    String analyzeExcelAndGenerateMd(MultipartFile file, String time, String remark) throws Exception;
    
    
    /**
     * 获取Excel文件中所有cell的值
     * 
     * @param file Excel文件
     * @return 包含所有cell信息的字符串
     */
    String getAllCellValues(MultipartFile file) throws Exception;
}
