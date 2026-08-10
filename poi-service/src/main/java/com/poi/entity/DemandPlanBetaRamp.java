package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * Beta~Ramp 项目标记表实体
 */
@Data
@TableName("demand_plan_beta_ramp")
public class DemandPlanBetaRamp {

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

    @TableField("created_at")
    private LocalDateTime createdAt;
}
