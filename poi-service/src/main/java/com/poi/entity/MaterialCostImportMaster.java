package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 物耗导入主表
 */
@Data
@TableName("material_cost_import_master")
public class MaterialCostImportMaster {
    
    /**
     * 导入ID（自增主键）
     */
    @TableId(type = IdType.AUTO)
    private Integer importId;
    
    /**
     * 年份
     */
    private Integer year;
    
    /**
     * 月份（1-12）
     */
    private Integer month;
    
    /**
     * 版本号（如：v1, v2, v3，自动生成）
     */
    private String version;
    
    /**
     * 备注
     */
    private String remarks;
    
    /**
     * 文件ID（关联excel_files表，存储HTML日志文件路径）
     */
    private Integer fileId;
    
    /**
     * HTML日志文件路径
     */
    private String htmlFilePath;
    
    /**
     * Excel数据JSON（存储所有行数据，每行是一个对象，key为列名）
     */
    private String dataJson;

    /**
     * 表头样式JSON（列名 -> 背景色十六进制，如 #B7DEE8）
     */
    private String headerStyleJson;
    
    /**
     * 创建时间
     */
    private LocalDateTime createdAt;
}

