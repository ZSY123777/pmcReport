package com.poi.service.impl;

import com.alibaba.fastjson.JSON;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.poi.entity.ReportColumnSettings;
import com.poi.mapper.ReportColumnSettingsMapper;
import com.poi.service.ReportColumnSettingsService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;

/**
 * 通用报表列设置服务实现类
 */
@Slf4j
@Service
public class ReportColumnSettingsServiceImpl implements ReportColumnSettingsService {
    
    @Autowired
    private ReportColumnSettingsMapper settingsMapper;
    
    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean saveSettings(String reportType, Map<String, Object> settings) {
        try {
            log.info("保存报表列设置，报表类型：{}", reportType);
            
            // 将设置对象转换为JSON字符串
            String selectedColumnsJson = JSON.toJSONString(settings.get("selectedColumns"));
            String columnGroupsJson = JSON.toJSONString(settings.get("columnGroups"));
            String currentGroupId = (String) settings.get("currentGroupId");
            
            // 查询是否已存在设置（使用默认userId为null，表示全局设置）
            LambdaQueryWrapper<ReportColumnSettings> queryWrapper = new LambdaQueryWrapper<>();
            queryWrapper.eq(ReportColumnSettings::getReportType, reportType)
                    .isNull(ReportColumnSettings::getUserId);
            ReportColumnSettings existingSettings = settingsMapper.selectOne(queryWrapper);
            
            if (existingSettings != null) {
                // 更新现有设置
                LambdaUpdateWrapper<ReportColumnSettings> updateWrapper = new LambdaUpdateWrapper<>();
                updateWrapper.eq(ReportColumnSettings::getReportType, reportType)
                        .isNull(ReportColumnSettings::getUserId)
                        .set(ReportColumnSettings::getSelectedColumns, selectedColumnsJson)
                        .set(ReportColumnSettings::getColumnGroups, columnGroupsJson)
                        .set(ReportColumnSettings::getCurrentGroupId, currentGroupId)
                        .set(ReportColumnSettings::getUpdatedAt, LocalDateTime.now());
                
                int updated = settingsMapper.update(null, updateWrapper);
                log.info("✅ 更新报表列设置成功，报表类型：{}，影响行数：{}", reportType, updated);
                return updated > 0;
            } else {
                // 创建新设置
                ReportColumnSettings newSettings = new ReportColumnSettings();
                newSettings.setReportType(reportType);
                newSettings.setUserId(null); // 全局设置
                newSettings.setSelectedColumns(selectedColumnsJson);
                newSettings.setColumnGroups(columnGroupsJson);
                newSettings.setCurrentGroupId(currentGroupId);
                newSettings.setCreatedAt(LocalDateTime.now());
                newSettings.setUpdatedAt(LocalDateTime.now());
                
                int inserted = settingsMapper.insert(newSettings);
                log.info("✅ 创建报表列设置成功，报表类型：{}，影响行数：{}", reportType, inserted);
                return inserted > 0;
            }
        } catch (Exception e) {
            log.error("❌ 保存报表列设置失败，报表类型：{}", reportType, e);
            return false;
        }
    }
    
    @Override
    public Map<String, Object> loadSettings(String reportType) {
        try {
            log.info("加载报表列设置，报表类型：{}", reportType);
            
            // 查询设置（使用默认userId为null，表示全局设置）
            LambdaQueryWrapper<ReportColumnSettings> queryWrapper = new LambdaQueryWrapper<>();
            queryWrapper.eq(ReportColumnSettings::getReportType, reportType)
                    .isNull(ReportColumnSettings::getUserId);
            ReportColumnSettings settings = settingsMapper.selectOne(queryWrapper);
            
            if (settings == null) {
                log.info("未找到报表列设置，报表类型：{}", reportType);
                return null;
            }
            
            // 将JSON字符串转换为对象
            Map<String, Object> result = new HashMap<>();
            result.put("selectedColumns", JSON.parseArray(settings.getSelectedColumns(), String.class));
            result.put("columnGroups", JSON.parseArray(settings.getColumnGroups(), Map.class));
            result.put("currentGroupId", settings.getCurrentGroupId());
            
            log.info("✅ 加载报表列设置成功，报表类型：{}", reportType);
            return result;
        } catch (Exception e) {
            log.error("❌ 加载报表列设置失败，报表类型：{}", reportType, e);
            return null;
        }
    }
}

