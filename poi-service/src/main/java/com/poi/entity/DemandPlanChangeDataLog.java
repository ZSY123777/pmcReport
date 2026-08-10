package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 需求计划「变更数据」修改日志（不记录用户，仅记录变更前/后数据）
 */
@Data
@TableName("demand_plan_change_data_log")
public class DemandPlanChangeDataLog {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("year")
    private Integer year;

    @TableField("pc")
    private String pc;

    @TableField("product_group")
    private String productGroup;

    @TableField("pm")
    private String pm;

    @TableField("project_name")
    private String projectName;

    @TableField("project_code")
    private String projectCode;

    @TableField("site")
    private String site;

    @TableField("line_type")
    private String lineType;

    @TableField("process")
    private String process;

    @TableField("process_cycle")
    private String processCycle;

    @TableField("item")
    private String item;

    @TableField("operation_id")
    private String operationId;

    @TableField("change_type")
    private String changeType; // INSERT / UPDATE / DELETE

    /**
     * 变更列 keys：如 ["2026/1/1","2026/1/8"...]
     */
    @TableField("changed_period_keys")
    private String changedPeriodKeys;

    /**
     * period_data JSON（变更前）
     */
    @TableField("period_before")
    private String periodBefore;

    /**
     * period_data JSON（变更后）
     */
    @TableField("period_after")
    private String periodAfter;

    @TableField("created_at")
    private LocalDateTime createdAt;

    /**
     * 被「恢复数据」操作置为失效的旧记录（仅展示置灰，不删除）
     */
    @TableField("is_obsolete")
    private Boolean obsolete;
}

