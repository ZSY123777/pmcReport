package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 需求计划良率表实体（demandPlan 页面 - 良率 Tab）
 */
@Data
@TableName("demand_plan_yield")
public class DemandPlanYieldData {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("year")
    private Integer year;

    @TableField("aux_col")
    private String auxCol;

    @TableField("aux_item")
    private String auxItem;

    @TableField("module_output_aux")
    private String moduleOutputAux;

    @TableField("monthly_aux")
    private String monthlyAux;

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

    @TableField("avg_val")
    private String avgVal;

    /** 周期数据 JSON，如 {"2026/1/1":"100",...} */
    @TableField("period_data")
    private String periodData;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
