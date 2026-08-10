package com.poi.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 年度预算表
 */
@Data
@TableName("budget_year")
public class BudgetYear {
    
    /**
     * 年份
     */
    private Integer year;
    
    /**
     * 主分类
     */
    private String mainCategory;
    
    /**
     * 子分类
     */
    private String subCategory;
    
    /**
     * 美元小计
     */
    private BigDecimal subTotalUsd;
    
    /**
     * 人民币小计
     */
    private BigDecimal subTotalRmb;
    
    /**
     * 汇率
     */
    private BigDecimal exchangeRate;
    
    /**
     * 状态
     */
    private String status;
    
    /**
     * 创建时间
     */
    private LocalDateTime createdAt;
    
    /**
     * 创建人
     */
    private String createdBy;
    
    /**
     * 版本号（用于关联主表）
     */
    private String version;
}

