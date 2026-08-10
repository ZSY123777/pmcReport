package com.poi.dto;

import lombok.Data;
import java.math.BigDecimal;
import java.util.Map;

/**
 * 预算年度数据DTO（包含合计信息）
 * 用于前端展示，所有计算在后端使用BigDecimal完成
 */
@Data
public class BudgetYearWithSubtotalDTO {
    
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
     * 美元小计（字符串格式，确保精度）
     */
    private String subTotalUsd;
    
    /**
     * 人民币小计（字符串格式，确保精度）
     */
    private String subTotalRmb;
    
    /**
     * 汇率（字符串格式，确保精度）
     */
    private String exchangeRate;
    
    /**
     * 版本号
     */
    private String version;
    
    /**
     * 各年度的数据（key: 年份, value: {usd: 字符串, rmb: 字符串}）
     * 用于前端展示多年数据
     */
    private Map<Integer, YearData> yearData;
    
    /**
     * 年度数据内部类
     */
    @Data
    public static class YearData {
        /**
         * 美元金额（字符串格式）
         */
        private String usd;
        
        /**
         * 人民币金额（字符串格式）
         */
        private String rmb;
    }
    
    /**
     * 合计信息（用于分类合计行）
     */
    @Data
    public static class SubtotalInfo {
        /**
         * 分类名称
         */
        private String category;
        
        /**
         * 各年度的合计数据（key: 年份, value: {usd: 字符串, rmb: 字符串}）
         */
        private Map<Integer, YearData> subtotals;
    }
}

