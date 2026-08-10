package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/** 暂时无法出口料号（纯展示/CRUD） */
@Data
@TableName("out_th_blocked_model")
public class OutThBlockedModel {
    @TableId(type = IdType.AUTO)
    private Long id;
    @TableField("model")
    private String model;
    @TableField("remark")
    private String remark;
    @TableField("created_by")
    private String createdBy;
    @TableField("updated_by")
    private String updatedBy;
    @TableField("created_at")
    private LocalDateTime createdAt;
    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
