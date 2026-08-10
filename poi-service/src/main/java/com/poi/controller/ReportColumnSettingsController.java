package com.poi.controller;

import com.poi.common.Result;
import com.poi.service.ReportColumnSettingsService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * 通用报表列设置控制器
 * 支持多个报表类型：materialCost（物料成本）、budget（预算）等
 */
@Slf4j
@RestController
@RequestMapping("/report/settings")
public class ReportColumnSettingsController {
    
    @Autowired
    private ReportColumnSettingsService reportColumnSettingsService;
    
    /**
     * 保存列设置
     * 
     * @param reportType 报表类型（如：materialCost、budget等）
     * @param settings 设置对象（包含selectedColumns, columnGroups, currentGroupId）
     */
    @PostMapping("/{reportType}")
    public Result<?> saveSettings(
            @PathVariable String reportType,
            @RequestBody Map<String, Object> settings) {
        try {
            log.info("收到保存列设置请求，报表类型：{}", reportType);
            boolean success = reportColumnSettingsService.saveSettings(reportType, settings);
            if (success) {
                return Result.success("保存成功");
            } else {
                return Result.error("保存失败");
            }
        } catch (Exception e) {
            log.error("保存列设置失败，报表类型：{}", reportType, e);
            return Result.error("保存失败: " + e.getMessage());
        }
    }
    
    /**
     * 加载列设置
     * 
     * @param reportType 报表类型（如：materialCost、budget等）
     */
    @GetMapping("/{reportType}")
    public Result<?> loadSettings(@PathVariable String reportType) {
        try {
            log.info("收到加载列设置请求，报表类型：{}", reportType);
            Map<String, Object> settings = reportColumnSettingsService.loadSettings(reportType);
            if (settings == null) {
                return Result.error("设置不存在");
            }
            return Result.success("查询成功", settings);
        } catch (Exception e) {
            log.error("加载列设置失败，报表类型：{}", reportType, e);
            return Result.error("加载失败: " + e.getMessage());
        }
    }
}

