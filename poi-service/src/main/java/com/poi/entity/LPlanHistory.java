package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * LPlan历史表实体（用于光学投产基础数据）
 */
@Data
@TableName("lplan_history")
public class LPlanHistory {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("operation_type")
    private String operationType; // 操作类型：INSERT, UPDATE, DELETE

    @TableField("table_name")
    private String tableName; // 表名：lplan_basic_data

    @TableField("record_id")
    private Long recordId; // 关联的基础数据表ID

    @TableField("project")
    private String project; // 项目

    @TableField("project_no")
    private String projectNo; // 项目号

    @TableField("year")
    private Integer year; // 年份

    @TableField("old_data")
    private String oldData; // JSON格式的旧数据

    @TableField("new_data")
    private String newData; // JSON格式的新数据

    @TableField("operation_time")
    private LocalDateTime operationTime; // 操作时间

    @TableField("operator")
    private String operator; // 操作人

    @TableField("remarks")
    private String remarks; // 备注
}
