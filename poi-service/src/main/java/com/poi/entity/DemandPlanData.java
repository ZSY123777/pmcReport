package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 需求计划表实体（demandPlan 页面专用）
 */
@Data
@TableName("demand_plan_data")
public class DemandPlanData {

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

    @TableField("project_sort_order")
    private Integer projectSortOrder;

    /** 周期数据 JSON：周列 key → 界面展示值（手填与公式结果均存此） */
    @TableField("period_data")
    private String periodData;

    /** 与 period_data 周键对齐：manual=真手填，formula=公式生成；落库时由服务层按合并后的 period_data 整表对齐写入 */
    @TableField("period_cell_source")
    private String periodCellSource;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
