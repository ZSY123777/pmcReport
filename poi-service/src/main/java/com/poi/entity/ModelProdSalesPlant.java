package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 机种产销可配置厂别（存库）：厂别代码 + 排序 + 启用。
 */
@Data
@TableName("model_prod_sales_plant")
public class ModelProdSalesPlant {

    @TableId(type = IdType.AUTO)
    private Long id;

    @TableField("plant_code")
    private String plantCode;

    /** 改名前的页签名，多个用换行隔开。生成时把旧页签和公式改成当前厂别。 */
    @TableField("former_codes")
    private String formerCodes;

    @TableField("sort_no")
    private Integer sortNo;

    private Boolean enabled;

    @TableField("updated_by")
    private String updatedBy;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
