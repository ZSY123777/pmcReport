package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 机种产销表头步骤说明（UI 六步） */
@Data
@TableName("model_prod_sales_header_step")
public class ModelProdSalesHeaderStep {

    @TableId(value = "step_key", type = IdType.INPUT)
    private String stepKey;

    private String title;

    private String note;

    @TableField("needs_period")
    private Boolean needsPeriod;

    @TableField("sort_order")
    private Integer sortOrder;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
