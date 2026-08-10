package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 预算导入主表
 */
@Data
@TableName("budget_import_master")
public class BudgetImportMaster {
    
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
     * 版本号（如：v1, v2, v3）
     */
    private String version;
    
    /**
     * 备注
     */
    private String remarks;
    
    /**
     * 文件ID（关联excel_files表）
     */
    private Integer fileId;
    
    /**
     * 创建时间
     */
    private LocalDateTime createdAt;
}

