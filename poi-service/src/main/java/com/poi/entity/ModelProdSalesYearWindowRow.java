package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 产销年度窗口：一行。 */
@Data
@TableName("model_prod_sales_year_window")
public class ModelProdSalesYearWindowRow {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("effective_from")
    private String effectiveFrom;

    @TableField("plant_years")
    private String plantYears;

    @TableField("project_years")
    private String projectYears;

    @TableField("updated_by")
    private String updatedBy;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
