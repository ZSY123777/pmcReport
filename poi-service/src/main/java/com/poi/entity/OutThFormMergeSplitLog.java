package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("out_th_form_merge_split_log")
public class OutThFormMergeSplitLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    @TableField("op_type")
    private String opType;
    @TableField("source_form_ids")
    private String sourceFormIds;
    @TableField("target_form_ids")
    private String targetFormIds;
    @TableField("reason")
    private String reason;
    @TableField("username")
    private String username;
    @TableField("created_at")
    private LocalDateTime createdAt;
}
