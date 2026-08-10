package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 通用报表列设置实体
 * 支持多个报表类型：materialCost（物料成本）、budget（预算）等
 */
@Data
@TableName("report_column_settings")
public class ReportColumnSettings {
    
    /**
     * 主键ID
     */
    @TableId(type = IdType.AUTO)
    private Integer id;
    
    /**
     * 报表类型（如：materialCost、budget等）
     */
    private String reportType;
    
    /**
     * 用户ID（预留，如果以后需要多用户）
     */
    private String userId;
    
    /**
     * 选中的列（JSON数组字符串）
     */
    private String selectedColumns;
    
    /**
     * 列分组（JSON数组字符串）
     */
    private String columnGroups;
    
    /**
     * 当前选中的分组ID
     */
    private String currentGroupId;
    
    /**
     * 创建时间
     */
    private LocalDateTime createdAt;
    
    /**
     * 更新时间
     */
    private LocalDateTime updatedAt;
}

