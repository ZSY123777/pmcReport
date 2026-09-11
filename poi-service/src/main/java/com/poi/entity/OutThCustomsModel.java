package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 报关资料料号清单：料号在此列表中则台账「报关资料」自动为「有」（料号按核心号模糊匹配） */
@Data
@TableName("out_th_customs_model")
public class OutThCustomsModel {
    @TableId(type = IdType.AUTO)
    private Long id;
    @TableField("model")
    private String model;
    /** 品名 */
    @TableField("product_name")
    private String productName;
    /** 确认状态：待确认 / 已确认 */
    @TableField("confirm_status")
    private String confirmStatus;
    @TableField("created_by")
    private String createdBy;
    @TableField("updated_by")
    private String updatedBy;
    @TableField("created_at")
    private LocalDateTime createdAt;
    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
