package com.poi.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("out_th_form_status_log")
public class OutThFormStatusLog {
    @TableId(type = IdType.AUTO)
    private Long id;
    @TableField("form_id")
    private Long formId;
    @TableField("from_status")
    private String fromStatus;
    @TableField("to_status")
    private String toStatus;
    @TableField("reason")
    private String reason;
    @TableField("username")
    private String username;
    @TableField("created_at")
    private LocalDateTime createdAt;
}
