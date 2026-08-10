package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 需求计划单元格备注
 */
@Data
@TableName("demand_plan_cell_note")
public class DemandPlanCellNote {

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

    @TableField("column_key")
    private String columnKey;

    @TableField("note_content")
    private String noteContent;

    @TableField("created_at")
    private LocalDateTime createdAt;
}

