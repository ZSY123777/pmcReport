package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 上部 Total：kind=group 是集团勾选的类别，kind=dept 是后面的部门。 */
@Data
@TableName("model_prod_sales_top_layout")
public class ModelProdSalesTopLayoutRow {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String kind;

    private String label;

    @TableField("sort_no")
    private Integer sortNo;

    @TableField("updated_by")
    private String updatedBy;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
