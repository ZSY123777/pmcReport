package com.poi.service;

import java.util.Map;

/**
 * 通用报表列设置服务接口
 * 支持多个报表类型：materialCost（物料成本）、budget（预算）等
 */
public interface ReportColumnSettingsService {
    
    /**
     * 保存列设置
     * 
     * @param reportType 报表类型（如：materialCost、budget等）
     * @param settings 设置对象（包含selectedColumns, columnGroups, currentGroupId）
     * @return 是否保存成功
     */
    boolean saveSettings(String reportType, Map<String, Object> settings);
    
    /**
     * 加载列设置
     * 
     * @param reportType 报表类型（如：materialCost、budget等）
     * @return 设置对象，如果不存在则返回null
     */
    Map<String, Object> loadSettings(String reportType);
}

