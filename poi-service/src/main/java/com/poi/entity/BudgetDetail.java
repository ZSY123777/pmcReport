package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 预算详情表
 */
@Data
@TableName("budget_detail")
public class BudgetDetail {

    /**
     * ID（自增主键）
     */
    @TableId(type = IdType.AUTO)
    private Integer id;

    /**
     * 年份
     */
    @TableField("year")
    private Integer year;

    /**
     * 版本号
     */
    private String version;

    /**
     * 详情数据（JSON格式，存储所有列的数据）
     */
    @TableField("detail_data")
    private String detailData;

    /**
     * 扩展JSON字段（后续使用）
     */
    @TableField("extend_json")
    private String extendJson;

    /**
     * 创建时间
     */
    @TableField("created_at")
    private LocalDateTime createdAt;
}

